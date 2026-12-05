package com.safelayer

import com.safelayer.model.CallAttestation
import com.safelayer.model.CallerRisk
import com.safelayer.model.DemoData
import com.safelayer.model.Incident
import com.safelayer.model.RiskEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RiskEngineTest {
    @Test fun digitalArrestIsHighRisk() {
        assertEquals("HIGH", RiskEngine.text(DemoData.scenarios.getValue("Digital arrest")).riskLevel)
    }

    @Test fun safeEducationTextDoesNotTriggerCredentialWarning() {
        assertEquals(0, RiskEngine.text("Never share your OTP. We will never ask for a code.").riskScore)
    }

    @Test fun carrierFailureOverridesContactRecognition() {
        assertEquals(CallerRisk.SCAM, RiskEngine.caller("+10000000000", CallAttestation.FAILED, true, true, false))
    }

    @Test fun missingCallerIdIsUnavailable() {
        assertEquals(CallerRisk.UNAVAILABLE, RiskEngine.caller(null, CallAttestation.UNAVAILABLE, false, false, false))
    }

    @Test fun unknownCallerRemainsUnverifiedAfterCarrierAttestation() {
        assertEquals(CallerRisk.UNVERIFIED, RiskEngine.caller("+10000000000", CallAttestation.PASSED, false, false, false))
    }

    @Test fun redactionRemovesSensitiveFields() {
        val output = RiskEngine.redact("PIN is 123456, password: private-example, hello@example.com")
        assertFalse(output.contains("123456") || output.contains("private-example") || output.contains("hello@example.com"))
    }

    @Test fun escalationIsIdempotentAndStopsAfterAcknowledgment() {
        val incident = Incident("fictional", score = 100, summary = "Synthetic", createdAt = 0,
            escalationDeadline = 30000, recipients = listOf("Primary"))
        assertEquals(incident, DemoData.advance(incident, 29999))
        val escalated = DemoData.advance(incident, 30000)
        assertEquals(listOf("Primary", "Secondary"), escalated.recipients)
        assertEquals(escalated, DemoData.advance(escalated, 40000))
        val acknowledged = incident.copy(status = "ACKNOWLEDGED")
        assertEquals(acknowledged, DemoData.advance(acknowledged, 40000))
    }
}
