package com.safelayer.model

import kotlinx.serialization.Serializable

enum class CallerRisk(val label: String) {
    TRUSTED("Trusted circle member"), KNOWN("Known contact"), UNVERIFIED("Unverified caller"),
    SCAM("Potential scam"), UNAVAILABLE("Verification unavailable")
}
enum class CallAttestation { PASSED, FAILED, UNAVAILABLE }
enum class Role { USER, GUARDIAN }

@Serializable
data class Analysis(
    val summary: String,
    val riskScore: Int,
    val riskLevel: String,
    val manipulationIndicators: List<String> = emptyList(),
    val suspiciousStatements: List<String> = emptyList(),
    val recommendedActions: List<String> = emptyList(),
    val source: String = "Local rules"
)

@Serializable
data class Incident(
    val id: String,
    val protectedUserId: String = "",
    val protectedName: String = "Demo protected user",
    val type: String = "CALL",
    val score: Int,
    val summary: String,
    val createdAt: Long,
    val status: String = "OPEN",
    val escalationDeadline: Long? = null,
    val recipients: List<String> = emptyList(),
    val shared: Boolean = false,
    val latestReview: String? = null,
    val caller: String = "",
    val reportReference: String = ""
)

@Serializable
data class Profile(
    val role: Role,
    val name: String,
    val phone: String,
    val dateOfBirth: String,
    val consent: Boolean,
    val relationship: String = "",
    val qualification: String = ""
)

fun reportDraft(incident: Incident): String = buildString {
    appendLine("Cybercrime complaint draft")
    appendLine("Incident identifier: ${incident.id}")
    appendLine("Date and time: ${java.time.Instant.ofEpochMilli(incident.createdAt)}")
    appendLine("Channel or event: ${incident.type}")
    if (incident.caller.isNotEmpty()) appendLine("Reported number: ${incident.caller}")
    appendLine("Description: ${incident.summary}")
    appendLine("Guardian review: ${incident.latestReview?.replace('_', ' ') ?: "Pending"}")
    appendLine("Financial loss: [add amount or state none]")
    appendLine("Complainant and evidence: [add only details you approve]")
}
