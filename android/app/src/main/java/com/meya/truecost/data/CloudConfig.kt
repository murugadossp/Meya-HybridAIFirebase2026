package com.meya.truecost.data

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.meya.truecost.BuildConfig

/**
 * Safely initializes Firebase & App Check only when google-services.json has been configured.
 * Mirrors ios/TrueCost/Services/CloudConfig.swift so the app runs cleanly without cloud credentials.
 */
object CloudConfig {
    private const val TAG = "MeyaCloudConfig"

    /** Same fallback chain as iOS (CloudConfig.swift) and Web (firebase-config.js). */
    val cloudModels: List<String> = listOf(
        "gemini-4-hydrogen",
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite"
    )

    @Volatile
    var isConfigured: Boolean = false
        private set

    fun start(context: Context) {
        if (isConfigured) return
        try {
            val app = FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(context)
            if (app == null) {
                Log.i(TAG, "Firebase not configured (google-services.json absent). On-device & sample modes active.")
                isConfigured = false
                return
            }
            installAppCheck()
            isConfigured = true
            Log.i(TAG, "Firebase initialized with App Check (${if (BuildConfig.DEBUG) "Debug" else "Play Integrity"}).")
        } catch (e: Exception) {
            Log.w(TAG, "Firebase initialization skipped: ${e.message}")
            isConfigured = false
        }
    }

    private fun installAppCheck() {
        if (BuildConfig.DEBUG) {
            // Load DebugAppCheckProviderFactory reflectively so release builds don't depend on debugImplementation.
            runCatching {
                val clazz = Class.forName("com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory")
                val factory = clazz.getMethod("getInstance").invoke(null) as com.google.firebase.appcheck.AppCheckProviderFactory
                Firebase.appCheck.installAppCheckProviderFactory(factory)
            }.onFailure {
                Log.w(TAG, "Could not install DebugAppCheckProviderFactory: ${it.message}")
            }
        } else {
            Firebase.appCheck.installAppCheckProviderFactory(
                PlayIntegrityAppCheckProviderFactory.getInstance()
            )
        }
    }
}
