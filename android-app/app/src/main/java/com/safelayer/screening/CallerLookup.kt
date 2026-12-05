package com.safelayer.screening

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.safelayer.model.CallerRisk
import com.safelayer.model.CallAttestation
import com.safelayer.model.RiskEngine
import com.safelayer.SafeLayerApp
import java.security.MessageDigest

fun normalizePhone(raw: String?, region: String = "IN"): String? = runCatching {
    val parser = PhoneNumberUtil.getInstance()
    val number = parser.parse(raw, region)
    if (parser.isPossibleNumber(number)) parser.format(number, PhoneNumberUtil.PhoneNumberFormat.E164) else null
}.getOrNull()

fun numberKey(number: String): String =
    MessageDigest.getInstance("SHA-256").digest(number.toByteArray()).joinToString("") { "%02x".format(it) }

suspend fun evaluateNumber(app: SafeLayerApp, number: String?, attestation: CallAttestation): CallerRisk {
    val scope = app.cloud?.currentUid ?: "device"
    val flag = number?.let { app.database.safety().flag(scope, numberKey(it), System.currentTimeMillis()) }
    val guardian = number?.let { app.database.safety().flag(scope, "guardian:" + numberKey(it), System.currentTimeMillis()) }
    val known = number?.let { lookup(app, it) } != null
    return RiskEngine.caller(number, attestation, guardian == "GUARDIAN", known, flag == "REPORTED")
}

private fun lookup(context: Context, number: String): String? {
    if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
    val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
    return runCatching { contactName(context.contentResolver, uri) }.getOrNull()
}

private fun contactName(resolver: ContentResolver, uri: Uri) =
    resolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
