package com.safelayer.model

object RiskEngine {
    private data class Signal(val label: String, val weight: Int, val pattern: Regex)

    private fun signal(label: String, weight: Int, pattern: String) =
        Signal(label, weight, Regex(pattern, RegexOption.IGNORE_CASE))

    private val signals = listOf(
        signal("Digital arrest or police impersonation", 45, "digital arrest|arrest warrant|police.{0,50}(custody|investigation|payment)"),
        signal("Request for a private code", 45, "(tell|share|send|read|provide|give|enter).{0,36}(otp|pin|password|cvv|verification code)"),
        signal("Pressure to transfer money", 35, "(send|transfer|pay|deposit).{0,45}(money|fee|amount|payment|rupees|account|funds)"),
        signal("Threat or urgency", 20, "immediately|within (ten|five|[0-9]+) minutes|will be arrested|account.{0,24}(blocked|freeze)"),
        signal("Secrecy or isolation", 20, "do not tell|don.t tell|keep (this|it) secret|stay on (this|the) call"),
        signal("Remote access request", 45, "install.{0,32}(anydesk|teamviewer|remote access)|share your screen"),
        signal("Unverified bank or family identity", 18, "calling from.{0,28}bank|this is your (son|daughter)"),
        signal("Suspicious investment or refund", 24, "guaranteed returns|double your money|pay.{0,24}to receive.{0,15}refund"),
    )
    private val education = Regex("(never|do not|don.t)\\s+(share|give|send|provide|tell|enter|read)|we (will )?never ask", RegexOption.IGNORE_CASE)
    private val privateNumbers = Regex("\\b(?:[0-9][ -]?){4,}\\b")
    private val privateLabels = Regex("\\b(otp|pin|password|passcode|cvv|verification code)\\s*(?:is\\s+|[:=]\\s*)[\\w-]+", RegexOption.IGNORE_CASE)
    private val privateLinks = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val privateEmails = Regex("\\b[\\w.%+-]+@[\\w.-]+\\.[a-z]{2,}\\b", RegexOption.IGNORE_CASE)

    fun redact(text: String): String =
        privateLinks.replace(privateEmails.replace(privateLabels.replace(privateNumbers.replace(text, "[number removed]"), "\$1 [removed]"), "[email removed]"), "[link removed]")

    fun text(transcript: String): Analysis {
        val sentences = transcript.split('.', '!', '?', ';', '\n').filterNot(education::containsMatchIn)
        val matches = signals.filter { signal -> sentences.any(signal.pattern::containsMatchIn) }
        val score = matches.sumOf { it.weight }.coerceAtMost(100)
        val level = when {
            transcript.isBlank() -> "INSUFFICIENT"
            score >= 70 -> "HIGH"
            score >= 35 -> "SUSPICIOUS"
            else -> "LOW"
        }
        val summary = when {
            transcript.isBlank() -> "Enter a transcript or analyze an authorized recording when Gemini is available."
            matches.isEmpty() -> "No strong signals were found in the text. Verify the caller through a number you already trust."
            else -> "This conversation contains signals for ${matches.joinToString(", ") { it.label.lowercase() }}. End the call and verify the claim independently."
        }
        return Analysis(summary, score, level, matches.map { it.label },
            recommendedActions = listOf("End the call if pressured.", "Call a number you already trust.", "Keep codes and passwords private."))
    }

    fun caller(number: String?, attestation: CallAttestation, trusted: Boolean, known: Boolean, reported: Boolean): CallerRisk =
        when {
            attestation == CallAttestation.FAILED || reported -> CallerRisk.SCAM
            number.isNullOrBlank() -> CallerRisk.UNAVAILABLE
            trusted -> CallerRisk.TRUSTED
            known -> CallerRisk.KNOWN
            else -> CallerRisk.UNVERIFIED
        }
}
