package com.safelayer

import android.app.Application
import androidx.room.Room
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.safelayer.database.RetentionWorker
import com.safelayer.database.SafetyDatabase
import com.safelayer.repository.CloudRepository
import com.safelayer.repository.LocalRepository
import java.util.concurrent.TimeUnit

class SafeLayerApp : Application() {
    val database by lazy { Room.databaseBuilder(this, SafetyDatabase::class.java, "safety.db").build() }
    val local by lazy { LocalRepository(database) }
    var cloud: CloudRepository? = null
        private set

    override fun onCreate() {
        super.onCreate()
        cloud = configureCloud()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("local-evidence-retention", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RetentionWorker>(12, TimeUnit.HOURS).build())
    }

    private fun configureCloud(): CloudRepository? {
        if (listOf(BuildConfig.FIREBASE_APP_ID, BuildConfig.FIREBASE_PROJECT_ID,
                BuildConfig.FIREBASE_PUBLIC_KEY, BuildConfig.BACKEND_URL).any(String::isBlank)) return null
        val backend = BuildConfig.BACKEND_URL
        if (!backend.startsWith("https://") && !(BuildConfig.DEBUG &&
                Regex("^http://(10\\.0\\.2\\.2|localhost)(:[0-9]+)?/?$").matches(backend))) return null
        return runCatching {
            FirebaseApp.initializeApp(this, FirebaseOptions.Builder()
                .setProjectId(BuildConfig.FIREBASE_PROJECT_ID).setApplicationId(BuildConfig.FIREBASE_APP_ID)
                .setApiKey(BuildConfig.FIREBASE_PUBLIC_KEY).setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID).build())
            CloudRepository(backend)
        }.getOrNull()
    }
}
