package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "SanFlixAuth"

private fun isFirebaseReady(context: Context): Boolean {
    return FirebaseApp.getApps(context.applicationContext).isNotEmpty() ||
        runCatching { FirebaseApp.initializeApp(context.applicationContext) != null }.getOrDefault(false)
}

private fun resolveDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier(
        "default_web_client_id",
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId) }
        .getOrNull()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

suspend fun attemptAutoSignIn(
    activity: Activity,
    credentialManager: CredentialManager
): FirebaseUser? {
    if (!isFirebaseReady(activity)) return null
    val webClientId = resolveDefaultWebClientId(activity) ?: return null
    val googleIdOption = GetGoogleIdOption.Builder()
        .setServerClientId(webClientId)
        .setFilterByAuthorizedAccounts(true)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    return try {
        val result = credentialManager.getCredential(activity, request)
        val credential = result.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
            Firebase.auth.signInWithCredential(firebaseCred).await().user
        } else {
            null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: NoCredentialException) {
        Log.d(TAG, "No authorized credential for auto sign-in: ${e.message}")
        null
    } catch (e: GetCredentialCancellationException) {
        Log.w(TAG, "Silent auto sign-in cancelled by user", e)
        null
    } catch (e: Exception) {
        Log.d(TAG, "Silent auto sign-in skipped: ${e.message}")
        null
    }
}

suspend fun onGoogleSignInClicked(
    activity: Activity,
    credentialManager: CredentialManager
): Result<FirebaseUser> {
    return try {
        if (!isFirebaseReady(activity)) {
            return Result.failure(
                IllegalStateException(
                    "Firebase is not configured in this APK build (google-services.json missing)."
                )
            )
        }
        val webClientId = resolveDefaultWebClientId(activity)
            ?: return Result.failure(
                IllegalStateException(
                    "Google Sign-In is not configured in this APK build (default_web_client_id missing)."
                )
            )
        val signInOption = GetSignInWithGoogleOption.Builder(webClientId)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        val result = credentialManager.getCredential(activity, request)
        val credential = result.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
            val user = Firebase.auth.signInWithCredential(firebaseCred).await().user
                ?: return Result.failure(
                    IllegalStateException("Google Sign-In succeeded but user session was empty.")
                )
            Result.success(user)
        } else {
            Result.failure(IllegalStateException("Unexpected credential type received."))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: GetCredentialCancellationException) {
        Log.w(TAG, "User cancelled Google Sign-In", e)
        Result.failure(IllegalStateException("Sign-in cancelled"))
    } catch (e: NoCredentialException) {
        Log.w(TAG, "No Google credential available (check Google account & SHA-1 fingerprint)", e)
        Result.failure(
            IllegalStateException(
                "No Google account available or app SHA-1 fingerprint not authorized in Firebase."
            )
        )
    } catch (e: Exception) {
        Log.e(TAG, "Google Sign-In failed: ${e.message}", e)
        Result.failure(e)
    }
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "ClearCredentialState notice: ${e.message}")
            }
            runCatching { Firebase.auth.signOut() }
                .onFailure { err -> Log.w(TAG, "Firebase signOut skipped: ${err.message}") }
        }
        onSignOutComplete()
    }
}
