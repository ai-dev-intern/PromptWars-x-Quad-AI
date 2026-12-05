package com.safelayer.repository

import android.content.ContentResolver
import android.net.Uri
import android.util.Base64
import com.safelayer.model.Analysis
import com.safelayer.model.RiskEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class AnalysisRepository(private val cloud: CloudRepository?) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun analyze(id: String, text: String, consent: Boolean, audio: Pair<String, ByteArray>?): Analysis {
        val local = RiskEngine.text(text)
        if (!consent || cloud?.currentUid == null) return local
        val result = cloud.post("calls/analyze", buildJsonObject {
            put("callId", id); put("transcript", RiskEngine.redact(text)); put("cloudConsent", true)
            if (audio != null) put("audio", buildJsonObject {
                put("mimeType", audio.first); put("data", Base64.encodeToString(audio.second, Base64.NO_WRAP))
            })
        })
        val model = json.decodeFromString<Analysis>(checkNotNull(result["analysis"]).toString())
        return if (result["source"].toString() == "\"GEMINI\"") model.copy(source = "Gemini")
        else local.copy(source = "Local rules / Gemini unavailable")
    }
}

suspend fun readAudio(resolver: ContentResolver, uri: Uri): Pair<String, ByteArray>? = withContext(Dispatchers.IO) {
    val supported = setOf("audio/wav", "audio/mpeg", "audio/mp4", "audio/ogg", "audio/flac", "audio/aac")
    val mime = when (val type = resolver.getType(uri)) {
        "audio/x-wav", "audio/wave" -> "audio/wav"
        "audio/x-m4a" -> "audio/mp4"
        else -> type
    } ?: return@withContext null
    if (mime !in supported) return@withContext null
    val max = 1_500_000
    resolver.openInputStream(uri)?.use { stream ->
        val buffer = ByteArray(max + 1)
        var offset = 0
        while (offset < buffer.size) {
            val count = stream.read(buffer, offset, buffer.size - offset)
            if (count <= 0) break
            offset += count
        }
        if (offset in 1..max) mime to buffer.copyOf(offset) else null
    }
}
