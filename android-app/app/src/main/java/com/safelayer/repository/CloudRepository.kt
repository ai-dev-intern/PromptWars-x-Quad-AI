package com.safelayer.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.messaging.FirebaseMessaging
import com.safelayer.model.Incident
import com.safelayer.model.Profile
import com.safelayer.model.Role
import com.safelayer.network.SafetyApi
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class CloudRepository(baseUrl: String) {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance().apply {
        firestoreSettings = com.google.firebase.firestore.FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(com.google.firebase.firestore.MemoryCacheSettings.newBuilder().build())
            .build()
    }
    private val client = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
    private val api = Retrofit.Builder().baseUrl(baseUrl.trimEnd('/') + "/").client(client)
        .addConverterFactory(Json.asConverterFactory("application/json".toMediaType()))
        .build().create(SafetyApi::class.java)

    val currentUid: String? get() = auth.currentUser?.uid

    suspend fun authenticate(email: String, password: String, register: Boolean): Boolean {
        if (register) {
            val user = auth.createUserWithEmailAndPassword(email, password).await().user ?: return false
            user.sendEmailVerification().await()
            return false
        }
        val user = auth.signInWithEmailAndPassword(email, password).await().user ?: return false
        return user.isEmailVerified
    }

    suspend fun role(): Role? {
        val uid = currentUid ?: return null
        if (auth.currentUser?.isEmailVerified != true) return null
        val profile = db.document("users/$uid").get(Source.SERVER).await()
        return profile.getString("role")?.let(Role::valueOf)
    }

    suspend fun saveProfile(profile: Profile) {
        val data = Json { encodeDefaults = true }.encodeToJsonElement(profile) as JsonObject
        post("profile", data, freshToken = true)
    }

    suspend fun post(path: String, body: JsonObject, freshToken: Boolean = false): JsonObject =
        api.post("api/$path", token(freshToken), body)

    private suspend fun token(forceRefresh: Boolean = false): String {
        val token = auth.currentUser?.getIdToken(forceRefresh)?.await()?.token ?: error("Sign in first.")
        return "Bearer $token"
    }

    suspend fun registerPush(deviceId: String) {
        val registration = FirebaseMessaging.getInstance().token.await()
        post("devices/register", buildJsonObject { put("id", deviceId); put("token", registration) })
    }

    suspend fun signOut(deviceId: String) {
        if (currentUid != null) runCatching { api.delete("api/devices/$deviceId", token()) }
        runCatching { FirebaseMessaging.getInstance().deleteToken().await() }
        auth.signOut()
    }

    fun userIncidents(uid: String) = callbackFlow {
        val listener = db.collection("users/$uid/incidents").orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(50).addSnapshotListener { snapshot, error ->
                if (error != null) close(error)
                else trySend(snapshot?.documents.orEmpty().mapNotNull(::toIncident))
            }
        awaitClose { listener.remove() }
    }

    fun guardianIncidents(uid: String) = callbackFlow {
        val family = db.collection("users/$uid/protectedUsers")
        val subscriptions = mutableListOf<com.google.firebase.firestore.ListenerRegistration>()
        val results = mutableMapOf<String, List<Incident>>()
        var generation = 0
        val listener = family.addSnapshotListener { snapshot, error ->
            if (error != null) { close(error); return@addSnapshotListener }
            val version = ++generation
            subscriptions.forEach { it.remove() }
            subscriptions.clear()
            results.clear()
            trySend(emptyList())
            for (owner in snapshot?.documents.orEmpty()) {
                val ownerId = owner.id
                subscriptions += db.collection("users/$ownerId/incidents").whereArrayContains("recipients", uid)
                    .limit(50).addSnapshotListener listen@ { rows, failure ->
                        if (version != generation) return@listen
                        if (failure != null) results.remove(ownerId)
                        else results[ownerId] = rows?.documents.orEmpty().mapNotNull(::toIncident)
                        trySend(results.values.flatten().sortedByDescending { it.createdAt })
                    }
            }
        }
        awaitClose { listener.remove(); subscriptions.forEach { it.remove() } }
    }

    fun circle(uid: String, role: Role) = callbackFlow {
        val path = if (role == Role.USER) "guardianCircles/$uid" else "guardianProfiles/$uid"
        val listener = db.document(path).addSnapshotListener { document, error ->
            if (error != null) close(error)
            else trySend(document?.data.orEmpty())
        }
        awaitClose { listener.remove() }
    }

    private fun toIncident(doc: DocumentSnapshot): Incident? {
        if (!doc.exists()) return null
        return Incident(doc.id, doc.getString("protectedUserId").orEmpty(), doc.getString("protectedName").orEmpty(),
            doc.getString("type") ?: "CALL", doc.getLong("score")?.toInt() ?: 0, doc.getString("summary").orEmpty(),
            doc.getLong("createdAt") ?: 0, doc.getString("status") ?: "OPEN", doc.getLong("escalationDeadline"),
            (doc.get("recipients") as? List<*>)?.filterIsInstance<String>().orEmpty(),
            doc.getBoolean("shared") ?: false, doc.getString("latestReview"))
    }
}
