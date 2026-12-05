package com.safelayer.screening

import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.Connection
import com.safelayer.SafeLayerApp
import com.safelayer.model.CallerRisk
import com.safelayer.model.CallAttestation
import com.safelayer.model.Incident
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class IncomingCallService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) return
        val app = application as SafeLayerApp
        val number = normalizePhone(details.handle?.takeIf { it.scheme == "tel" }?.schemeSpecificPart)
        val attestation = when (details.callerNumberVerificationStatus) {
            Connection.VERIFICATION_STATUS_FAILED -> CallAttestation.FAILED
            Connection.VERIFICATION_STATUS_PASSED -> CallAttestation.PASSED
            else -> CallAttestation.UNAVAILABLE
        }
        val handler = Handler(Looper.getMainLooper())
        val responded = AtomicBoolean(false)
        val release = Runnable {
            if (responded.compareAndSet(false, true)) {
                respondToCall(details, CallResponse.Builder().setDisallowCall(false).build())
            }
        }
        handler.postDelayed(release, 3500)
        scope.launch {
            val risk = try {
                withTimeout(3500) { kotlinx.coroutines.withContext(Dispatchers.IO) { evaluateNumber(app, number, attestation) } }
            } catch (_: TimeoutCancellationException) {
                CallerRisk.UNAVAILABLE
            } catch (_: Exception) {
                CallerRisk.UNAVAILABLE
            }
            handler.removeCallbacks(release)
            release.run()
            if (risk == CallerRisk.SCAM || risk == CallerRisk.UNVERIFIED) {
                safetyNotification(app, "Check the incoming call", "Open SAFE Layer for safety steps.", 700)
            }
            val userScope = app.cloud?.currentUid ?: "device"
            runCatching {
                app.local.save(userScope, Incident(UUID.randomUUID().toString(), score = if (risk == CallerRisk.SCAM) 75 else 0,
                    summary = "${risk.label}. Network verification: ${attestation.name.lowercase()}.",
                    createdAt = System.currentTimeMillis(), caller = number.orEmpty()))
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}
