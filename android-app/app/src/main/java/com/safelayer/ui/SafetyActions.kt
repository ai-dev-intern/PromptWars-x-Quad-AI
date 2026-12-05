package com.safelayer.ui

import androidx.room.withTransaction
import com.safelayer.SafeLayerApp
import com.safelayer.database.CallerFlag
import com.safelayer.model.CallAttestation
import com.safelayer.model.Incident
import com.safelayer.screening.evaluateNumber
import com.safelayer.screening.normalizePhone
import com.safelayer.screening.numberKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URI

fun SafetyViewModel.incidentAction(record: Incident, action: String, decision: String? = null) = runAction {
    if (state.value.demo || record.protectedUserId.isBlank()) {
        app.local.edit(localScope(), record.id) {
            when (action) {
                "acknowledge" -> it.copy(status = "ACKNOWLEDGED", escalationDeadline = null)
                "review" -> it.copy(latestReview = decision)
                "resolve" -> it.copy(status = "RESOLVED", escalationDeadline = null)
                else -> it
            }
        }
    } else cloud?.post("incidents/${record.id}/$action", buildJsonObject {
        put("owner", record.protectedUserId)
        if (decision != null) put("decision", decision)
    })
    notify("Incident updated.")
}

fun SafetyViewModel.deleteLocal(record: Incident) = runAction {
    app.local.delete(localScope(), record.id)
    notify("Local record deleted.")
}

fun SafetyViewModel.saveReference(record: Incident, reference: String) = runAction {
    if (reference.isBlank()) { notify("Enter the reference issued by the official portal."); return@runAction }
    val current = record.copy(reportReference = reference.take(80))
    app.local.save(localScope(), current)
    notify("Official reference saved on this phone.")
}

fun SafetyViewModel.invite(email: String, slot: String, result: (String) -> Unit) = runAction {
    val response = checkNotNull(cloud).post("guardians/invite", buildJsonObject { put("email", email.trim()); put("slot", slot) })
    result(response["code"].toString().trim('"'))
}

fun SafetyViewModel.revoke(slot: String) = runAction {
    checkNotNull(cloud).post("guardians/revoke", buildJsonObject { put("slot", slot) })
    notify("Guardian access revoked.")
}

fun SafetyViewModel.respondInvite(code: String, accept: Boolean) = runAction {
    checkNotNull(cloud).post("guardians/accept", buildJsonObject { put("code", code.trim()); put("accept", accept) })
    notify(if (accept) "Invitation accepted." else "Invitation declined.")
}

fun SafetyViewModel.assess(choices: List<String>) = runAction {
    val result = checkNotNull(cloud).post("guardians/assessment", buildJsonObject {
        put("choices", JsonArray(choices.map(::JsonPrimitive)))
    })
    notify(if (result["passed"].toString() == "true") "Assessment passed. Your proof review is pending."
        else "Review the safety questions and try again.")
}

fun SafetyViewModel.checkNumber(input: String, result: (String) -> Unit) = runAction {
    val number = normalizePhone(input)
    if (number == null) { result("Enter a valid telephone number, including the country code if outside India."); return@runAction }
    if (state.value.demo) { result("Demo mode uses fictional callers. Try a scenario under Shield."); return@runAction }
    val risk = withContext(Dispatchers.IO) { evaluateNumber(app, number, CallAttestation.UNAVAILABLE) }
    result("${risk.label}. Device checks complete.")
    if (state.value.signedIn) {
        val response = cloud?.post("calls/verify", buildJsonObject { put("phone", number) })
        val reputation = when (response?.get("status").toString()) {
            "\"CHECKED\"" -> if (response?.get("flagged").toString() == "true") "IPQS flagged this number." else "IPQS found no strong indicators."
            else -> "IPQS unavailable. Verify using the official I4C portal."
        }
        result("${risk.label}. $reputation")
    }
}

fun SafetyViewModel.flagNumber(input: String) = runAction {
    if (state.value.demo) { notify("Demo mode does not mark real numbers."); return@runAction }
    val number = normalizePhone(input)
    if (number == null) { notify("Enter a valid phone number."); return@runAction }
    app.database.safety().saveFlag(CallerFlag(localScope(), numberKey(number), "REPORTED",
        System.currentTimeMillis() + 7 * 24 * 60 * 60 * 1000))
    notify("Number flagged on this phone for seven days.")
}

fun SafetyViewModel.scanLink(input: String, result: (String) -> Unit) = runAction {
    val url = Regex("https?://[^\\s<>]+", RegexOption.IGNORE_CASE).find(input.take(2048))?.value?.trimEnd('.', ',', ')')
    val parsed = url?.let { runCatching { URI(it) }.getOrNull() }
    val host = parsed?.host?.lowercase()
    if (url == null || parsed == null || host == null || parsed.userInfo != null) {
        result("Paste an HTTP or HTTPS link with a valid domain.")
        return@runAction
    }
    val risky = parsed.path?.endsWith(".apk", ignoreCase = true) == true || host.startsWith("xn--") ||
        host in setOf("bit.ly", "tinyurl.com", "t.co")
    if (state.value.demo && host.endsWith(".invalid")) {
        result("Synthetic example: Potential scam. Do not open unfamiliar links.")
        return@runAction
    }
    result(if (risky) "Suspicious link format. Do not open it." else "No strong local indicators. Check the sender independently.")
    if (!state.value.demo && state.value.signedIn) {
        val response = cloud?.post("links/scan", buildJsonObject { put("url", url) })
        val threats = response?.get("threats") as? JsonArray
        if (!threats.isNullOrEmpty()) result("Potential scam. Google Safe Browsing found a known threat.")
        else if (response?.get("status").toString() != "\"CHECKED\"") notify("Online reputation unavailable. The displayed result uses local checks.")
    }
}

suspend fun cacheGuardianNumbers(app: SafeLayerApp, uid: String, circle: Map<String, Any>) {
    val dao = app.database.safety()
    app.database.withTransaction {
        dao.clearGuardianFlags(uid)
        for (slot in listOf("primary", "secondary")) {
            val phone = normalizePhone(circle["${slot}Phone"] as? String) ?: continue
            dao.saveFlag(CallerFlag(uid, "guardian:" + numberKey(phone), "GUARDIAN",
                System.currentTimeMillis() + 60 * 60 * 1000))
        }
    }
}
fun SafetyViewModel.clearAnalysis() { data.update { it.copy(analysis = null) } }
