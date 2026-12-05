package com.safelayer.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safelayer.SafeLayerApp
import com.safelayer.model.Analysis
import com.safelayer.model.Incident
import com.safelayer.model.Role
import com.safelayer.model.Profile
import com.safelayer.model.RiskEngine
import com.safelayer.repository.AnalysisRepository
import com.safelayer.repository.deviceId
import com.safelayer.repository.readAudio
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class ScreenState(
    val demo: Boolean = true, val role: Role = Role.USER, val signedIn: Boolean = false,
    val profileNeeded: Boolean = false, val busy: Boolean = false, val notice: String = "",
    val history: List<Incident> = emptyList(), val remote: List<Incident> = emptyList(),
    val circle: Map<String, Any> = emptyMap(), val analysis: Analysis? = null,
    val activeId: String? = null, val now: Long = System.currentTimeMillis()
)

class SafetyViewModel(application: Application) : AndroidViewModel(application) {
    internal val app = application as SafeLayerApp
    internal val cloud get() = app.cloud
    internal val data = MutableStateFlow(ScreenState())
    val state = data.asStateFlow()
    val cloudAvailable get() = cloud != null
    internal val scope get() = viewModelScope
    private var listeners = mutableListOf<Job>()

    init {
        observe()
        scope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                data.update { it.copy(now = now) }
                val pending = state.value.history.filter { it.escalationDeadline != null }.map { it.id }
                if (state.value.demo && pending.isNotEmpty()) runCatching { app.local.advanceDemo(pending, now) }
                delay(1000)
            }
        }
    }

    internal fun localScope(): String = if (state.value.demo) "demo" else cloud?.currentUid ?: "device"
    fun notify(message: String) { data.update { it.copy(notice = message) } }

    fun switchMode(demo: Boolean, role: Role = Role.USER) {
        if (state.value.busy) return
        data.value = ScreenState(demo = demo, role = role)
        observe()
        if (!demo && cloud?.currentUid != null) runAction { enterAccount() }
    }

    fun authenticate(email: String, password: String, register: Boolean) = runAction {
        val repository = checkNotNull(cloud)
        if (!repository.authenticate(email.trim(), password, register)) {
            notify("Check your email for the verification link, then sign in again.")
            return@runAction
        }
        enterAccount()
    }

    private suspend fun enterAccount() {
        val role = checkNotNull(cloud).role()
        data.update { it.copy(signedIn = true, profileNeeded = role == null, role = role ?: it.role) }
        observe()
        if (role == Role.GUARDIAN) notify("Enable app notifications to receive background alerts.")
    }

    fun saveProfile(profile: Profile) = runAction {
        checkNotNull(cloud).saveProfile(profile)
        enterAccount()
    }

    fun signOut() = runAction {
        checkNotNull(cloud).signOut(deviceId(app))
        data.value = ScreenState(demo = false, busy = true)
        observe()
    }

    fun enablePush() = runAction {
        checkNotNull(cloud).registerPush(deviceId(app))
        notify("This device is registered for guardian push alerts.")
    }

    fun analyze(transcript: String, consent: Boolean, recording: Uri?, demoAudio: Boolean) = runAction {
        if (transcript.isBlank() && recording == null && !demoAudio) {
            notify("Enter what the caller said or select an authorized recording.")
            return@runAction
        }
        val offline = state.value.demo || !consent || !state.value.signedIn
        val audio = when {
            offline -> null
            demoAudio -> "audio/wav" to app.assets.open("demo-arrest.wav").use { it.readBytes() }
            recording != null -> readAudio(app.contentResolver, recording)
            else -> null
        }
        if (recording != null && audio == null && !offline) notify("Use an MP3, WAV, M4A, OGG, AAC or FLAC recording up to 1.5 MB.")
        val id = UUID.randomUUID().toString()
        val result = if (offline) RiskEngine.text(transcript)
        else try { AnalysisRepository(cloud).analyze(id, transcript, consent, audio) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { RiskEngine.text(transcript).copy(source = "Local rules / Gemini unavailable") }
        data.update { it.copy(analysis = result) }
        if (transcript.isBlank() && result.source != "Gemini") notify("Audio analysis needs a configured Gemini connection. A transcript can be checked on this device.")
    }

    fun newIncident(type: String, score: Int, summary: String, share: Boolean) = runAction {
        val current = state.value
        val recent = (current.history + current.remote).firstOrNull {
            it.type == type && it.status != "RESOLVED" && it.summary == RiskEngine.redact(summary) &&
                System.currentTimeMillis() - it.createdAt < 30_000
        }
        val id = recent?.id ?: UUID.randomUUID().toString()
        val now = recent?.createdAt ?: System.currentTimeMillis()
        val both = type == "EMERGENCY" || type == "OTP_SAFETY"
        val recipients = if (!current.demo || !share) emptyList() else when {
            both -> listOf("Primary", "Secondary")
            score >= 35 -> listOf("Primary")
            else -> emptyList()
        }
        val incident = Incident(id, type = type, score = score, summary = RiskEngine.redact(summary), createdAt = now,
            recipients = recipients, shared = recipients.isNotEmpty(),
            escalationDeadline = if (current.demo && share && score >= 70 && !both) now + 30_000 else null)
        if (recent == null) app.local.save(localScope(), incident)
        data.update { it.copy(activeId = id) }
        if (!current.demo && current.signedIn) {
            val path = if (both) "emergency/activate" else "incidents/create"
            cloud?.post(path, buildJsonObject {
                put("id", id); put("score", score); put("summary", incident.summary)
                put("type", type); put("shareWithGuardians", share)
            })
            notify("Incident saved. Check its guardian-sharing status under Documents.")
        } else if (!current.demo) notify("Saved on this phone. Cloud alerts require sign-in and a verified guardian circle.")
    }

    fun runAction(block: suspend () -> Unit) {
        if (state.value.busy) return
        data.update { it.copy(busy = true, notice = "") }
        scope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (problem: Exception) { notify(actionError(problem)) }
            finally { data.update { it.copy(busy = false) } }
        }
    }

    private fun observe() {
        listeners.forEach { it.cancel() }
        listeners = mutableListOf(scope.launch {
            app.local.observe(localScope()).collect { rows -> data.update { it.copy(history = rows) } }
        })
        val repository = cloud ?: return
        val uid = repository.currentUid ?: return
        val current = state.value
        if (current.demo || !current.signedIn || current.profileNeeded) return
        val stream = if (current.role == Role.USER) repository.userIncidents(uid) else repository.guardianIncidents(uid)
        listeners += scope.launch {
            stream.collectSafely { rows -> data.update { it.copy(remote = rows) } }
        }
        listeners += scope.launch {
            repository.circle(uid, current.role).collectSafely { circle ->
                data.update { it.copy(circle = circle) }
                if (current.role == Role.USER) cacheGuardianNumbers(app, uid, circle)
            }
        }
    }

    private suspend fun <T> kotlinx.coroutines.flow.Flow<T>.collectSafely(block: suspend (T) -> Unit) {
        try { collect { block(it) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { notify("The live connection is unavailable. Local safety tools remain available.") }
    }
}

private fun actionError(problem: Exception): String {
    if (problem is retrofit2.HttpException) {
        val error = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(problem.response()?.errorBody()?.string().orEmpty())
                .let { it as? kotlinx.serialization.json.JsonObject }?.get("error")?.toString()?.trim('"')
        }.getOrNull()
        if (!error.isNullOrBlank()) return error.take(200)
    }
    return "This action could not finish. Check your connection and inputs, then try again. If you need help now, use the phone options."
}
