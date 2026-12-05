package com.safelayer.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.safelayer.model.Incident
import com.safelayer.model.Role
import com.safelayer.model.reportDraft
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun GuardianHome(state: ScreenState, alerts: () -> Unit) {
    val rows = if (state.demo) state.history.filter { it.recipients.isNotEmpty() } else state.remote
    Fact("Guardian inbox", "${rows.count { it.status == "OPEN" }} awaiting a response")
    Fact("Linked people", if (state.demo) "Demo protected user" else rows.map { it.protectedName }.distinct().joinToString().ifBlank { "No incident activity yet" })
    Fact("Verification", if (state.demo) "Verified in demonstration. Synthetic age and education proof."
        else state.circle["verificationStatus"]?.toString() ?: "Pending")
    Action("Open alerts", onClick = alerts)
}

@Composable
fun IncidentList(model: SafetyViewModel, state: ScreenState, reviewsOnly: Boolean) {
    val guardian = state.role == Role.GUARDIAN
    var demoGuardian by rememberSaveable { mutableStateOf("Primary") }
    if (guardian && state.demo) {
        Action("View as ${if (demoGuardian == "Primary") "Secondary" else "Primary"} Guardian", primary = false) {
            demoGuardian = if (demoGuardian == "Primary") "Secondary" else "Primary"
        }
        Notice("Viewing as $demoGuardian Guardian")
    }
    val rows = when {
        guardian && state.demo -> state.history.filter { demoGuardian in it.recipients }
        guardian -> state.remote
        else -> userRecords(state.remote, state.history)
    }.filter { !reviewsOnly || it.latestReview != null || it.status == "ACKNOWLEDGED" }
    if (rows.isEmpty()) Fact("No incidents here", "Incoming call checks and saved events appear here as they become available.")
    rows.forEach { record ->
        androidx.compose.runtime.key(record.id, record.protectedUserId) {
            IncidentCard(model, state, record, guardian)
        }
    }
    if (!guardian && !state.demo) {
        GuardianContactOptions(model, state)
        ExternalButton("National Cyber Crime Reporting Portal", REPORT) { model.notify("Open cybercrime.gov.in in your browser.") }
        ExternalButton("Call 1930 for financial fraud", "tel:1930") { model.notify("Dial 1930 on your phone.") }
    }
}

@Composable
private fun IncidentCard(model: SafetyViewModel, state: ScreenState, record: Incident, guardian: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(state.activeId == record.id) }
    val timestamp = remember(record.createdAt) {
        DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(record.createdAt))
    }
    Card {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (guardian) record.protectedName else record.type.replace('_', ' '), style = MaterialTheme.typography.titleLarge)
            Text("$timestamp · ${record.status.lowercase().replaceFirstChar(Char::uppercase)}")
            Text("${record.score} of 100 · ${record.summary}")
            if (record.caller.isNotBlank()) Text("Caller: ${record.caller}")
            if (record.recipients.isNotEmpty()) Text(if (state.demo) "Demo alerted: ${record.recipients.joinToString()}"
                else "Shared with ${record.recipients.size} guardian account(s)")
            else if (!guardian) Text("Saved without guardian sharing")
            record.escalationDeadline?.let {
                Text("Secondary guardian in ${((it - state.now + 999) / 1000).coerceAtLeast(0)} seconds if unacknowledged")
            }
            record.latestReview?.let { Text("Review: ${it.lowercase().replace('_', ' ')}") }
            Action(if (expanded) "Hide incident actions" else "Open incident actions", primary = false) { expanded = !expanded }
            if (expanded) IncidentActions(model, state, record, guardian)
        }
    }
}

@Composable
private fun IncidentActions(model: SafetyViewModel, state: ScreenState, record: Incident, guardian: Boolean) {
    if (guardian && record.status != "RESOLVED") {
        if (record.status == "OPEN") Action("I Am Responding", !state.busy) { model.incidentAction(record, "acknowledge") }
        Action("Suspected fraud", !state.busy, primary = false) { model.incidentAction(record, "review", "SUSPECTED_FRAUD") }
        Action("Confirmed independently", !state.busy, primary = false) { model.incidentAction(record, "review", "INDEPENDENTLY_VERIFIED") }
        Action("Insufficient information", !state.busy, primary = false) { model.incidentAction(record, "review", "INSUFFICIENT_INFORMATION") }
        Action("Recommend official reporting", !state.busy, primary = false) { model.incidentAction(record, "review", "RECOMMEND_REPORTING") }
        Action("User appears safe", !state.busy, primary = false) { model.incidentAction(record, "review", "USER_SAFE") }
    }
    if (!guardian && record.status != "RESOLVED") Action("I am safe / resolve", !state.busy) { model.incidentAction(record, "resolve") }
    ReportControls(model, state, record, guardian)
    if (!guardian && record.protectedUserId.isBlank()) Action("Delete local record", !state.busy, primary = false) {
        model.deleteLocal(record)
    }
}

@Composable
private fun ReportControls(model: SafetyViewModel, state: ScreenState, record: Incident, guardian: Boolean) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var reference by rememberSaveable { mutableStateOf(record.reportReference) }
    Action(if (open) "Close report draft" else "Prepare report draft", primary = false) {
        if (!open && draft.isEmpty()) draft = reportDraft(record)
        open = !open
    }
    if (!open) return
    Input("Editable report draft", draft, { draft = it.take(5000) }, lines = 4)
    Action("Copy draft", primary = false) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Complaint draft", draft))
        model.notify("Report draft copied.")
    }
    Action("Export draft", primary = false) { shareText(context, "Export report draft", draft) { model.notify("Export is unavailable on this device.") } }
    if (!state.demo) {
        ExternalButton("Open official reporting portal", REPORT) { model.notify("Open cybercrime.gov.in in your browser.") }
        if (!guardian) {
            Input("Official reference (after submitting)", reference, { reference = it.take(80) })
            Action("Save official reference on device", !state.busy, primary = false) { model.saveReference(record, reference) }
        }
    }
}

@Composable
private fun GuardianContactOptions(model: SafetyViewModel, state: ScreenState) {
    val context = LocalContext.current
    for (slot in listOf("primary", "secondary")) {
        val phone = state.circle["${slot}Phone"] as? String ?: continue
        if (com.safelayer.screening.normalizePhone(phone) == null) continue
        ExternalButton("Call $slot guardian", "tel:$phone") { model.notify("Open your phone app to dial.") }
    }
    Action("Share a help message", primary = false) {
        shareText(context, "Send a message to someone you trust",
            "I may be experiencing a scam. Please contact me on a number you already know.") {
            model.notify("Use your usual messaging app to contact someone you trust.")
        }
    }
}
private fun userRecords(remote: List<Incident>, local: List<Incident>): List<Incident> {
    val byId = local.associateBy { it.id }
    val enriched = remote.map { incident ->
        val copy = byId[incident.id] ?: return@map incident
        incident.copy(caller = copy.caller, reportReference = copy.reportReference)
    }
    return (enriched + local).distinctBy { it.id }.sortedByDescending { it.createdAt }
}