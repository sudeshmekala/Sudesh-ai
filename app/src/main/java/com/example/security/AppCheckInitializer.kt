package com.example.security

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private val appCheckInstallLock = Any()
@Volatile private var releaseAppCheckInstalled = false

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs =
                    context.getSharedPreferences(
                        "$DEBUG_STORE_PREFIX$persistenceKey",
                        Context.MODE_PRIVATE,
                    )
                // Synchronous commit() avoids race condition before DebugAppCheckProviderFactory reads it.
                prefs.edit().putString(DEBUG_SECRET_KEY, debugToken).commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance()
                .installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            ensureReleaseAppCheckInstalled(context)
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

fun ensureReleaseAppCheckInstalled(context: Context) {
    if (BuildConfig.DEBUG || releaseAppCheckInstalled) return
    synchronized(appCheckInstallLock) {
        if (releaseAppCheckInstalled) return
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            val appCtx = context.applicationContext ?: context
            val resId =
                appCtx.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", appCtx.packageName)
            if (resId != 0) {
                val siteKey = appCtx.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance()
                        .installAppCheckProviderFactory(
                            RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                        )
                    releaseAppCheckInstalled = true
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to install release App Check provider", e)
        }
    }
}

suspend fun refreshAppCheckTokenErrorOrNull(): String? {
    return withTimeoutOrNull(8_000L) {
        suspendCancellableCoroutine { cont ->
            try {
                FirebaseAppCheck.getInstance()
                    .getAppCheckToken(true)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) {
                            val err =
                                if (result.token.isBlank()) "Received blank App Check token."
                                else null
                            cont.resume(err)
                        }
                    }
                    .addOnFailureListener { e ->
                        if (cont.isActive) {
                            cont.resume(e.localizedMessage ?: e::class.simpleName ?: "Token fetch failed")
                        }
                    }
            } catch (e: Exception) {
                if (cont.isActive) {
                    cont.resume(e.localizedMessage ?: e::class.simpleName ?: "Token call failed")
                }
            }
        }
    } ?: "Timed out requesting App Check token."
}
