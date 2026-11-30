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
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val AUTH_TAG = "Auth"
private const val SIGN_IN_TIMEOUT_MS = 60_000L
private const val INSTANT_CANCEL_THRESHOLD_MS = 800L

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Checks for an existing Firebase session without triggering a blocking Credential Manager
 * prompt on startup (which can hang or trigger OS cooldowns before the user taps Sign In).
 */
fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
    } else {
        onUnauthenticated()
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
        return
    }
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Unable to open sign-in dialog from current context")
        return
    }

    scope.launch {
        val startedAt = System.currentTimeMillis()
        try {
            val primaryOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
            val primaryResult = requestGoogleCredential(
                activity = activity,
                credentialManager = credentialManager,
                request = GetCredentialRequest.Builder().addCredentialOption(primaryOption).build()
            )
            if (primaryResult == null) {
                onAuthError("Sign-in timed out. Please try again.")
                return@launch
            }
            signInWithGoogleCredential(primaryResult, onAuthSuccess, onAuthError)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            val elapsed = System.currentTimeMillis() - startedAt
            Log.w(AUTH_TAG, "Primary Google Sign-In cancelled after ${elapsed}ms: ${e.message}", e)
            // If Play Services immediately dismissed GetSignInWithGoogleOption, fall back to GetGoogleIdOption.
            if (elapsed < INSTANT_CANCEL_THRESHOLD_MS) {
                tryFallbackGoogleIdSignIn(
                    activity = activity,
                    credentialManager = credentialManager,
                    clientId = clientId,
                    onAuthSuccess = onAuthSuccess,
                    onAuthError = onAuthError,
                    onAuthCancelled = onAuthCancelled
                )
            } else {
                onAuthCancelled()
            }
        } catch (e: GetCredentialException) {
            Log.w(AUTH_TAG, "Primary Google Sign-In failed (${e.type}), trying fallback", e)
            tryFallbackGoogleIdSignIn(
                activity = activity,
                credentialManager = credentialManager,
                clientId = clientId,
                onAuthSuccess = onAuthSuccess,
                onAuthError = onAuthError,
                onAuthCancelled = onAuthCancelled
            )
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Sign in failed. Please try again.")
        }
    }
}

private suspend fun tryFallbackGoogleIdSignIn(
    activity: Activity,
    credentialManager: CredentialManager,
    clientId: String,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onAuthCancelled: () -> Unit
) {
    try {
        val fallbackOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(false)
            .build()
        val fallbackResult = requestGoogleCredential(
            activity = activity,
            credentialManager = credentialManager,
            request = GetCredentialRequest.Builder().addCredentialOption(fallbackOption).build()
        )
        if (fallbackResult == null) {
            onAuthError("Sign-in timed out. Please try again.")
            return
        }
        signInWithGoogleCredential(fallbackResult, onAuthSuccess, onAuthError)
    } catch (e: CancellationException) {
        throw e
    } catch (e: GetCredentialCancellationException) {
        Log.w(AUTH_TAG, "Fallback Google Sign-In cancelled: ${e.message}", e)
        onAuthCancelled()
    } catch (e: NoCredentialException) {
        Log.w(AUTH_TAG, "No Google credentials available", e)
        onAuthError("No Google account found on this device. Please sign in to a Google account in device Settings.")
    } catch (e: GetCredentialException) {
        Log.e(AUTH_TAG, "Fallback Google Sign-In error (${e.type})", e)
        onAuthError(e.localizedMessage ?: "Google Sign-In failed (${e.type}).")
    } catch (e: Exception) {
        Log.e(AUTH_TAG, "Fallback Google Sign-In failed", e)
        onAuthError(e.localizedMessage ?: "Sign in failed. Please try again.")
    }
}

private suspend fun requestGoogleCredential(
    activity: Activity,
    credentialManager: CredentialManager,
    request: GetCredentialRequest
): CustomCredential? = withTimeoutOrNull(SIGN_IN_TIMEOUT_MS) {
    val response = credentialManager.getCredential(activity, request)
    response.credential as? CustomCredential
}

private suspend fun signInWithGoogleCredential(
    credential: CustomCredential,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    if (credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
        Firebase.auth.signInWithCredential(
            GoogleAuthProvider.getCredential(idToken, null)
        ).await()
        onAuthSuccess()
    } else {
        onAuthError("Unexpected credential type received")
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
                Log.w(AUTH_TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
