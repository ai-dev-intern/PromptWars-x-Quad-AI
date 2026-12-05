package com.safelayer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.safelayer.model.DemoData

@Composable
fun UserHome(model: SafetyViewModel, state: ScreenState, screening: Boolean, tools: () -> Unit, documents: () -> Unit) {
    var emergency by rememberSaveable { mutableStateOf(false) }
    Fact("Detect. Protect. Connect. Prevent.", if (state.demo) "Try a simulated call and see what your guardians receive."
        else "If a caller pressures you, end the call and verify their claim independently.")
    Action("HELP NOW", !state.busy, danger = true) { emergency = true }
    Fact(if (state.demo) "Protection demonstration" else if (screening) "Call screening enabled" else "Call screening disabled",
        if (state.demo) "System calls and notifications are simulated in this view."
        else if (screening) "Your phone handles call controls. Alerts depend on notification permission."
        else "Enable the Android screening role in Shield. Manual checks remain available.")
    Fact("Your guardians", if (state.demo) "Primary and Secondary are fictional demo guardians."
        else "Primary: ${if (state.circle.containsKey("primary")) "Linked" else "Needs setup"}\nSecondary: ${if (state.circle.containsKey("secondary")) "Linked" else "Needs setup"}")
    val recent = (state.history + state.remote).maxByOrNull { it.createdAt }
    if (recent != null) Fact("Recent incident", recent.summary)
    Action("Check a call or link", onClick = tools)
    Action("During Call Documents", primary = false, onClick = documents)
    if (!state.demo) ExternalButton("Financial fraud helpline 1930", "tel:1930") { model.notify("Dial 1930 on your phone.") }
    if (emergency) EmergencyDialog(state, { emergency = false }) { share ->
        emergency = false
        model.newIncident("EMERGENCY", 100, "The user requested immediate help.", share)
        documents()
    }
}

@Composable
private fun EmergencyDialog(state: ScreenState, close: () -> Unit, confirm: (Boolean) -> Unit) {
    var share by rememberSaveable { mutableStateOf(state.demo) }
    AlertDialog(onDismissRequest = close, title = { Text("Get immediate help") }, text = {
        androidx.compose.foundation.layout.Column {
            Text("End the suspicious call. Keep verification codes and passwords private.")
            Check("Create alerts for both guardians", share) { share = it }
        }
    }, confirmButton = { TextButton({ confirm(share) }) { Text("Activate HELP NOW") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
fun ShieldTools(model: SafetyViewModel, state: ScreenState, shared: String, requestRole: () -> Unit,
                permissions: (Boolean) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(if (shared.isBlank()) "Call" else "Link") }
    LaunchedEffect(shared) { if (shared.isNotBlank()) tab = "Link" }
    Action(if (tab == "Call") "Call analysis selected" else "Analyze a call", primary = tab == "Call") { tab = "Call" }
    Action(if (tab == "Phone") "Number verification selected" else "Verify a phone number", primary = tab == "Phone") { tab = "Phone" }
    Action(if (tab == "Link") "Link scanning selected" else "Scan a suspicious link", primary = tab == "Link") { tab = "Link" }
    when (tab) {
        "Call" -> CallAnalysis(model, state)
        "Phone" -> PhoneTool(model)
        "Link" -> LinkTool(model, state, shared)
    }
    if (!state.demo) {
        Action("Enable Android call screening", primary = false, onClick = requestRole)
        Action("Allow contacts and safety notifications", primary = false) { permissions(true) }
    }
    Action(if (state.demo) "Demonstrate verification-code safety" else "Activate verification-code safety", !state.busy, primary = false) {
        model.newIncident("OTP_SAFETY", 100, "The user activated verification-code safety mode.", state.demo)
        model.notify("Keep the code private. End the call and contact a trusted person.")
    }
}

@Composable
private fun CallAnalysis(model: SafetyViewModel, state: ScreenState) {
    val context = LocalContext.current
    var transcript by rememberSaveable { mutableStateOf("") }
    var scenario by rememberSaveable { mutableStateOf("") }
    var rejected by rememberSaveable { mutableStateOf(false) }
    var consent by rememberSaveable { mutableStateOf(false) }
    var share by rememberSaveable { mutableStateOf(state.demo) }
    var recording by remember { mutableStateOf<Uri?>(null) }
    val selectAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { recording = it }
    if (state.demo) {
        Text("Simulate an incoming call", style = MaterialTheme.typography.titleLarge)
        DemoData.scenarios.keys.forEach { label ->
            Action(label, enabled = !state.busy, primary = false) { scenario = label; transcript = DemoData.scenarios.getValue(label); rejected = false; model.clearAnalysis() }
        }
        if (scenario.isNotBlank()) {
            val category = when (scenario) {
                "Saved contact" -> "Known contact"
                "Unrecognized caller" -> "Unverified caller"
                else -> "Potential scam"
            }
            RiskLabel(category)
            Fact(if (rejected) "Simulated call declined" else "Simulated incoming call", "Fictional caller: $scenario")
            Action("Decline simulated call", enabled = !rejected, danger = true) { rejected = true }
        }
    }
    Input("What did the caller say?", transcript, { transcript = it.take(8000); model.clearAnalysis() }, lines = 3)
    if (!state.demo && state.signedIn) {
        Action("Import authorized audio", !state.busy, primary = false) { selectAudio.launch(arrayOf("audio/*")) }
        if (recording != null) Text("Recording selected. Limit: 1.5 MB.")
        Check("I authorize sending this transcript or credential-free recording to Gemini", consent) { consent = it }
    }
    DemoAudio(context, model, state, consent)
    Action("Analyze", !state.busy) { model.analyze(transcript, consent, recording, false) }
    val result = state.analysis ?: return
    RiskLabel(result.riskLevel.lowercase().replaceFirstChar(Char::uppercase))
    Fact("${result.riskLevel.lowercase().replaceFirstChar(Char::uppercase)} / ${result.riskScore} of 100",
        "${result.summary}\nAnalysis: ${result.source}")
    result.manipulationIndicators.forEach { Text("• $it") }
    result.recommendedActions.forEach { Text(it) }
    Check("Share the incident summary with my guardians", share) { share = it }
    Action("Save incident", !state.busy) { model.newIncident("CALL", result.riskScore, result.summary, share) }
}

@Composable
private fun DemoAudio(context: Context, model: SafetyViewModel, state: ScreenState, consent: Boolean) {
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(Unit) { onDispose { player?.release() } }
    Action(if (player == null) "Play synthetic digital arrest recording" else "Stop recording playback", primary = false) {
        if (player != null) { player?.release(); player = null }
        else runCatching {
            context.assets.openFd("demo-arrest.wav").use { asset ->
                val next = MediaPlayer()
                try {
                    next.setDataSource(asset.fileDescriptor, asset.startOffset, asset.length)
                    next.setOnCompletionListener { it.release(); player = null }
                    next.prepare()
                    next.start()
                    player = next
                } catch (problem: Exception) { next.release(); throw problem }
            }
        }.onFailure { model.notify("Recording playback is unavailable.") }
    }
    if (!state.demo && state.signedIn) Action("Analyze synthetic recording with Gemini", consent && !state.busy, primary = false) {
        model.analyze(DemoData.scenarios.getValue("Digital arrest"), true, null, true)
    }
}

@Composable
private fun PhoneTool(model: SafetyViewModel) {
    val context = LocalContext.current
    var phone by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf("") }
    Input("Phone number", phone, { phone = it.take(30) })
    Action("Check phone number", !model.state.value.busy) { model.checkNumber(phone) { result = it } }
    Notice(result)
    Action("Flag this number on this phone", primary = false) { model.flagNumber(phone) }
    Action("Copy number for I4C", phone.isNotBlank(), primary = false) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Phone number", phone.removePrefix("+91")))
        model.notify("Number copied. The official I4C form requires manual entry and CAPTCHA.")
    }
    ExternalButton("Verify with I4C", I4C) { model.notify("Open the National Cyber Crime Reporting Portal in your browser.") }
}

@Composable
private fun LinkTool(model: SafetyViewModel, state: ScreenState, shared: String) {
    var link by rememberSaveable { mutableStateOf(shared) }
    var result by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(shared) { if (shared.isNotBlank()) link = shared }
    Input("Paste a link or message", link, { link = it.take(2048) }, lines = 2)
    if (state.demo) Action("Load synthetic suspicious link", primary = false) { link = "https://account-check.invalid/update.apk" }
    Action("Scan link", !state.busy) { model.scanLink(link) { result = it } }
    Notice(result)
}

@Composable
fun Check(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(value, change, modifier = androidx.compose.ui.Modifier.semantics {
            contentDescription = label
        })
        Text(label)
    }
}
