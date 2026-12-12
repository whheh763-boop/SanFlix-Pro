package com.example.ai

import android.content.Context
import android.content.Intent
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

/**
 * Configures Firebase App Check before any Firebase SDK or Compose UI initialization.
 * Must be called in MainActivity.onCreate() right after super.onCreate(savedInstanceState).
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    val app = FirebaseApp.initializeApp(context)
        ?: runCatching { FirebaseApp.getInstance() }.getOrNull()
        ?: return

    val appCheck = FirebaseAppCheck.getInstance(app)
    if (BuildConfig.DEBUG) {
        intent?.getStringExtra("FIREBASE_APPCHECK_DEBUG_TOKEN")
            ?.takeIf { it.isNotBlank() }
            ?.let { token ->
                val prefsName = "com.google.firebase.appcheck.debug.store.${app.persistenceKey}"
                context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                    .edit()
                    .putString("com.google.firebase.appcheck.debug.DEBUG_SECRET", token)
                    .commit()
            }
        appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
    } else {
        val resId = context.resources.getIdentifier(
            "recaptcha_site_key",
            "string",
            context.packageName
        )
        val siteKey = if (resId != 0) context.getString(resId) else ""
        if (siteKey.isNotEmpty()) {
            appCheck.installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance(siteKey)
            )
        }
    }
}
