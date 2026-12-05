package com.safelayer.network

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.safelayer.screening.safetyNotification

class SafetyPushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] == "SAFETY_ALERT") {
            safetyNotification(this, "SAFE Layer safety alert", "Open the guardian dashboard to review.", 701)
        }
    }
}
