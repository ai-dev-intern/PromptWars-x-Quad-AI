package com.safelayer.model

object DemoData {
    val scenarios = linkedMapOf(
        "Digital arrest" to "This is the police investigation unit. You are under digital arrest. Transfer the money immediately into our account. Do not tell your family. Stay on this call.",
        "Fake bank" to "I am calling from your bank. Share your verification code immediately or your account will be blocked. Install AnyDesk so I can help.",
        "Family impersonation" to "This is your son. I lost my phone. Send money immediately. Do not tell anyone.",
        "Saved contact" to "Can we meet tomorrow for lunch? Call me back when you have time.",
        "Unrecognized caller" to "Hello, please call me back when you can."
    )

    fun advance(record: Incident, now: Long): Incident {
        val deadline = record.escalationDeadline ?: return record
        if (record.status != "OPEN" || now < deadline) return record
        return record.copy(escalationDeadline = null, recipients = (record.recipients + "Secondary").distinct())
    }
}
