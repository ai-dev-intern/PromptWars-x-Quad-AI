package com.safelayer.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.safelayer.model.Profile
import com.safelayer.model.Role
import com.safelayer.screening.normalizePhone

@Composable
fun AccountScreen(model: SafetyViewModel, state: ScreenState) {
    Page(if (state.profileNeeded) "Finish account setup" else "SAFE Layer sign-in", PaddingValues(12.dp)) {
        Notice(state.notice)
        if (state.profileNeeded) ProfileFields(model, state)
        else Credentials(model, state)
        Action("Continue with demo", primary = false, enabled = !state.busy) { model.switchMode(true) }
    }
}

@Composable
private fun Credentials(model: SafetyViewModel, state: ScreenState) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var register by rememberSaveable { mutableStateOf(false) }
    Input("Email address", email, { email = it.take(254) })
    Input("Password", password, { password = it.take(128) }, password = true)
    if (register) Input("Confirm password", confirmation, { confirmation = it.take(128) }, password = true)
    Action(if (register) "Create account" else "Sign in", !state.busy && email.isNotBlank() && password.length >= 6 &&
        (!register || confirmation == password)) { model.authenticate(email, password, register) }
    Action(if (register) "Use an existing account" else "Create an account", !state.busy, primary = false) { register = !register }
}

@Composable
private fun ProfileFields(model: SafetyViewModel, state: ScreenState) {
    var guardian by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var birth by rememberSaveable { mutableStateOf("") }
    var relationship by rememberSaveable { mutableStateOf("") }
    var education by rememberSaveable { mutableStateOf("") }
    var agree by rememberSaveable { mutableStateOf(false) }
    Action(if (guardian) "Account type: Guardian" else "Account type: Protected User", primary = false) { guardian = !guardian }
    Input("Full name", name, { name = it.take(80) })
    Input("Phone number", phone, { phone = it.take(30) })
    Input("Date of birth (YYYY-MM-DD)", birth, { birth = it.take(10) })
    if (guardian) {
        Input("Relationship to protected user", relationship, { relationship = it.take(100) })
        Input("Highest educational qualification", education, { education = it.take(120) })
    }
    Fact("Your privacy", "The app shares an incident summary only with authorized guardians and when you choose sharing. Local records expire after seven days.")
    Check(if (guardian) "I accept privacy terms and guardian responsibilities" else "I consent to privacy terms and guardian-assisted protection", agree) { agree = it }
    Action("Save profile", !state.busy && agree) {
        val number = normalizePhone(phone)
        if (number == null || runCatching { java.time.LocalDate.parse(birth) }.isFailure || name.trim().length < 2) {
            model.notify("Check your name, phone number and date of birth.")
        } else model.saveProfile(Profile(if (guardian) Role.GUARDIAN else Role.USER, name.trim(), number, birth,
            agree, relationship.trim(), education.trim()))
    }
}

@Composable
fun CircleContent(model: SafetyViewModel, state: ScreenState, permissions: (Boolean) -> Unit) {
    if (state.demo) {
        Fact("Primary guardian", "Demo guardian Alex. Synthetic age and education proof approved.")
        Fact("Secondary guardian", "Demo guardian Jamie. Synthetic age and education proof approved.")
        Action(if (state.role == Role.USER) "Open demo guardian view" else "Open demo protected user view") {
            model.switchMode(true, if (state.role == Role.USER) Role.GUARDIAN else Role.USER)
        }
    } else if (!state.signedIn) {
        Fact("Guardian linking unavailable", "Build with Firebase and backend configuration to invite two guardians.")
    } else if (state.role == Role.USER) {
        GuardianSlot(model, state, "primary")
        GuardianSlot(model, state, "secondary")
    } else {
        GuardianSetup(model, state, permissions)
    }
}

@Composable
private fun GuardianSlot(model: SafetyViewModel, state: ScreenState, slot: String) {
    val context = LocalContext.current
    var email by rememberSaveable { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    val label = slot.replaceFirstChar(Char::uppercase)
    if (state.circle.containsKey(slot)) {
        Fact("$label guardian", "Invitation accepted.")
        val phone = state.circle["${slot}Phone"] as? String
        if (phone != null && normalizePhone(phone) != null) {
            ExternalButton("Call $slot guardian", "tel:$phone") { model.notify("Open your phone app to dial.") }
        }
        Action(if (confirmRemove) "Confirm $slot guardian removal" else "Remove $slot guardian", !state.busy, primary = false) {
            if (confirmRemove) { model.revoke(slot); confirmRemove = false } else confirmRemove = true
        }
    } else {
        Input("$label guardian email", email, { email = it.take(254) })
        Action("Create $slot invitation", !state.busy && email.isNotBlank()) { model.invite(email, slot) { code = it } }
        if (code.isNotBlank()) {
            Notice("Invitation expires in 24 hours. Share it only with the invited guardian.")
            Action("Copy $slot invitation code", primary = false) {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Guardian invitation", code))
            }
        }
    }
}

@Composable
private fun GuardianSetup(model: SafetyViewModel, state: ScreenState, permissions: (Boolean) -> Unit) {
    var code by remember { mutableStateOf("") }
    var answer1 by rememberSaveable { mutableStateOf(false) }
    var answer2 by rememberSaveable { mutableStateOf(false) }
    var answer3 by rememberSaveable { mutableStateOf(false) }
    Fact("Verification status", state.circle["verificationStatus"]?.toString() ?: "Pending")
    if (state.circle["verificationStatus"] != "Verified") {
        if (state.circle["verificationStatus"] == "Under Review") {
            Fact("Proof review pending", "The demo operator must independently review synthetic age and education documents. Keep real identification documents off the app.")
        } else {
            Check("I would end a coercive call", answer1) { answer1 = it }
            Check("I would verify using an official number", answer2) { answer2 = it }
            Check("I would keep verification codes private", answer3) { answer3 = it }
            Action("Submit safety assessment", !state.busy) {
                model.assess(listOf(if (answer1) "end_call" else "skip", if (answer2) "official_number" else "skip",
                    if (answer3) "keep_code_private" else "skip"))
            }
        }
    }
    Input("Invitation code", code, { code = it.take(40) })
    Action("Accept guardian invitation", !state.busy && code.isNotBlank()) { model.respondInvite(code, true) }
    Action("Decline invitation", !state.busy && code.isNotBlank(), primary = false) { model.respondInvite(code, false) }
    Action("Allow guardian notifications", !state.busy, primary = false) { permissions(false); model.enablePush() }
}
