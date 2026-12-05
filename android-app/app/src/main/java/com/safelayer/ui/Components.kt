package com.safelayer.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

const val I4C = "https://cybercrime.gov.in/Webform/suspect_search_repository.aspx"
const val REPORT = "https://cybercrime.gov.in/"

@Composable
fun Page(title: String, padding: PaddingValues, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        body()
    }
}

@Composable
fun Fact(title: String, detail: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(detail)
        }
    }
}

@Composable
fun Action(label: String, enabled: Boolean = true, danger: Boolean = false, primary: Boolean = true,
           onClick: () -> Unit) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    if (primary) Button(onClick, modifier, enabled = enabled,
        colors = if (danger) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        else ButtonDefaults.buttonColors()) { Text(label) }
    else OutlinedButton(onClick, modifier, enabled = enabled) { Text(label) }
}

@Composable
fun Input(label: String, value: String, onValueChange: (String) -> Unit, lines: Int = 1,
          password: Boolean = false) {
    OutlinedTextField(value, onValueChange, Modifier.fillMaxWidth(), label = { Text(label) }, minLines = lines,
        singleLine = lines == 1, visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None)
}

@Composable
fun Notice(message: String) {
    if (message.isNotBlank()) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.primary)
}

@Composable
fun ExternalButton(label: String, uri: String, onFailure: () -> Unit) {
    val context = LocalContext.current
    Action(label, primary = false) { openUri(context, uri, onFailure) }
}

fun openUri(context: Context, uri: String, failure: () -> Unit) {
    val action = if (uri.startsWith("tel:")) Intent.ACTION_DIAL else Intent.ACTION_VIEW
    runCatching { context.startActivity(Intent(action, Uri.parse(uri))) }.onFailure { failure() }
}

fun shareText(context: Context, heading: String, text: String, failure: () -> Unit) {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(intent, heading)) }.onFailure { failure() }
}

@Composable
fun RiskLabel(label: String) {
    val color = when (label) {
        "Trusted circle member", "Low" -> Color(0xFF126851)
        "Known contact" -> Color(0xFF194D9C)
        "Unverified caller", "Suspicious" -> Color(0xFF815300)
        "Potential scam", "High" -> Color(0xFFAB1827)
        else -> Color(0xFF4D5964)
    }
    Text(label, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
}