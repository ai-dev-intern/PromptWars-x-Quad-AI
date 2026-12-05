package com.safelayer.repository

import androidx.room.withTransaction
import com.safelayer.database.EVIDENCE_TTL
import com.safelayer.database.EvidenceRow
import com.safelayer.database.SafetyDatabase
import com.safelayer.model.DemoData
import com.safelayer.model.Incident
import com.safelayer.security.EvidenceCipher
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class LocalRepository(private val db: SafetyDatabase) {
    private val cipher = EvidenceCipher()
    private val dao = db.safety()

    fun observe(scope: String) = dao.observe(scope).map { rows ->
        rows.filter { it.createdAt > System.currentTimeMillis() - EVIDENCE_TTL }.mapNotNull(::read)
    }

    suspend fun save(scope: String, record: Incident) {
        dao.save(EvidenceRow(scope, record.id, record.createdAt,
            cipher.seal(Json.encodeToString(record), "$scope:${record.id}:${record.createdAt}")))
    }

    suspend fun edit(scope: String, id: String, change: (Incident) -> Incident) = db.withTransaction {
        val current = dao.find(scope, id)?.let(::read) ?: return@withTransaction
        val result = change(current)
        if (result != current) save(scope, result)
    }

    suspend fun advanceDemo(ids: List<String>, now: Long) {
        for (id in ids) edit("demo", id) { DemoData.advance(it, now) }
    }

    suspend fun delete(scope: String, id: String) = dao.delete(scope, id)

    private fun read(row: EvidenceRow): Incident? = runCatching {
        Json.decodeFromString<Incident>(cipher.open(row.payload, "${row.scope}:${row.id}:${row.createdAt}"))
    }.getOrNull()
}
