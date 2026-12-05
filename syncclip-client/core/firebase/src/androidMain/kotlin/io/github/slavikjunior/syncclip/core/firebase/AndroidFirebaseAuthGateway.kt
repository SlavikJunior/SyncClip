package io.github.slavikjunior.syncclip.core.firebase

import android.app.Activity
import androidx.credentials.CredentialManager
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellationException
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser as FirebaseSdkUser
import com.google.firebase.auth.AuthResult as FirebaseSdkAuthResult
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Firebase Auth через Google Play services.
 *
 * `authState` — `callbackFlow` поверх `AuthStateListener`: первое значение
 * приходит сразу после подписки, поэтому UI не ждёт события входа.
 */
public class AndroidFirebaseAuthGateway(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
) : FirebaseAuthGateway {

    override val supportsGoogleSignIn: Boolean = true

    override val supportsGithubSignIn: Boolean = true

    override val authState: Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.toAppUser()) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    override suspend fun currentUser(): FirebaseUser? = auth.currentUser?.toAppUser()

    override suspend fun signUpWithEmail(email: String, password: String): FirebaseAuthResult =
        runAuth { auth.createUserWithEmailAndPassword(email.trim(), password).awaitUser() }

    override suspend fun signInWithEmail(email: String, password: String): FirebaseAuthResult =
        runAuth { auth.signInWithEmailAndPassword(email.trim(), password).awaitUser() }

    override suspend fun signInWithGoogle(
        idToken: String,
        accessToken: String?,
    ): FirebaseAuthResult = runAuth {
        val credential = GoogleAuthProvider.getCredential(idToken, accessToken)
        auth.signInWithCredential(credential).awaitUser()
    }

    override suspend fun signInWithGoogle(): FirebaseAuthResult {
        val current = activityRef?.get()
            ?: return FirebaseAuthResult.Failure(FirebaseAuthFailure.UNKNOWN)
        return try {
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(
                    GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setServerClientId(GOOGLE_WEB_CLIENT_ID)
                        .setAutoSelectEnabled(false)
                        .build(),
                )
                .build()
            val response = CredentialManager.create(current).getCredential(current, request)
            val credential = response.credential
            if (
                credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val google = GoogleIdTokenCredential.createFrom(credential.data)
                when (val result = runAuth {
                    val firebase = GoogleAuthProvider.getCredential(google.idToken, null)
                    auth.signInWithCredential(firebase).awaitUser()
                }) {
                    is FirebaseAuthResult.Failure ->
                        if (result.reason == FirebaseAuthFailure.NOT_SUPPORTED) {
                            // Провайдер выключен в Firebase: это не отмена диалога.
                            FirebaseAuthResult.Failure(FirebaseAuthFailure.UNKNOWN)
                        } else {
                            result
                        }

                    is FirebaseAuthResult.Success -> result
                }
            } else {
                FirebaseAuthResult.Failure(FirebaseAuthFailure.UNKNOWN)
            }
        } catch (_: GetCredentialCancellationException) {
            // Пользователь закрыл системный диалог — это не ошибка формы.
            FirebaseAuthResult.Failure(FirebaseAuthFailure.CANCELLED)
        } catch (error: CancellationException) {
            throw error
        } catch (error: GetCredentialException) {
            FirebaseAuthResult.Failure(error.toFailure())
        } catch (error: Exception) {
            FirebaseAuthResult.Failure(error.toFailure())
        }
    }

    override suspend fun signInWithGithub(): FirebaseAuthResult {
        val current = activityRef?.get()
            ?: return FirebaseAuthResult.Failure(FirebaseAuthFailure.UNKNOWN)
        val provider = OAuthProvider.newBuilder("github.com")
            .setScopes(listOf("user:email"))
            .build()
        return try {
            runAuth { auth.startActivityForSignInWithProvider(current, provider).awaitUser() }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            FirebaseAuthResult.Failure(error.toFailure())
        }
    }

    override suspend fun sendPasswordReset(email: String): FirebaseOperationResult =
        try {
            auth.sendPasswordResetEmail(email.trim()).awaitResult()
            FirebaseOperationResult.Success
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            FirebaseOperationResult.Failure(error.toFailure())
        }

    override suspend fun idToken(forceRefresh: Boolean): String? =
        try {
            auth.currentUser?.getIdToken(forceRefresh)?.awaitResult()?.token
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            null
        }

    override suspend fun signOut() {
        auth.signOut()
    }

    private suspend fun runAuth(block: suspend () -> FirebaseSdkUser): FirebaseAuthResult =
        try {
            FirebaseAuthResult.Success(block().toAppUser())
        } catch (error: CancellationException) {
            // Отмена корутины не должна превращаться в ошибку входа.
            throw error
        } catch (error: Throwable) {
            FirebaseAuthResult.Failure(error.toFailure())
        }

    public companion object {
        // Credential Manager требует Activity; Koin-граф живёт в Application,
        // поэтому храним слабую ссылку и очищаем её в onDestroy.
        @Volatile
        private var activityRef: WeakReference<Activity>? = null

        public fun attachActivity(activity: Activity) {
            activityRef = WeakReference(activity)
        }

        public fun detachActivity(activity: Activity) {
            if (activityRef?.get() === activity) {
                activityRef = null
            }
        }
    }
}

private suspend fun Task<FirebaseSdkAuthResult>.awaitUser(): FirebaseSdkUser =
    awaitResult().user ?: error("Firebase Auth returned no user")

private fun FirebaseSdkUser.toAppUser(): FirebaseUser = FirebaseUser(
    uid = uid,
    email = email.orEmpty(),
    displayName = displayName,
    isEmailVerified = isEmailVerified,
)

private fun Throwable.toFailure(): FirebaseAuthFailure {
    if (this is GetCredentialException) {
        return if (message?.contains("network", ignoreCase = true) == true) {
            FirebaseAuthFailure.NETWORK
        } else {
            FirebaseAuthFailure.UNKNOWN
        }
    }
    val code = (this as? FirebaseAuthException)?.errorCode
    return when (code) {
        "ERROR_INVALID_CREDENTIALS",
        "ERROR_WRONG_PASSWORD",
        "ERROR_USER_NOT_FOUND",
        -> FirebaseAuthFailure.INVALID_CREDENTIALS

        "ERROR_EMAIL_ALREADY_IN_USE" -> FirebaseAuthFailure.EMAIL_ALREADY_IN_USE
        "ERROR_WEAK_PASSWORD" -> FirebaseAuthFailure.WEAK_PASSWORD
        "ERROR_INVALID_EMAIL" -> FirebaseAuthFailure.INVALID_EMAIL
        "ERROR_NETWORK_REQUEST_FAILED" -> FirebaseAuthFailure.NETWORK
        "ERROR_OPERATION_NOT_ALLOWED" -> FirebaseAuthFailure.NOT_SUPPORTED
        "ERROR_WEB_CONTEXT_CANCELED" -> FirebaseAuthFailure.CANCELLED
        else -> FirebaseAuthFailure.UNKNOWN
    }
}

/** Публичный Web OAuth client из google-services.json (не секрет). */
private const val GOOGLE_WEB_CLIENT_ID =
    "309517983717-u3n2acdig059v9ef8d52br50va8k9s39.apps.googleusercontent.com"
