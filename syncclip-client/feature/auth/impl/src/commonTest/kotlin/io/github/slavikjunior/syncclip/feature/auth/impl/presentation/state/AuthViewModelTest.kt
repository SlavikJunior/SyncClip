package io.github.slavikjunior.syncclip.feature.auth.impl.presentation.state

import app.cash.turbine.test
import io.github.slavikjunior.syncclip.feature.auth.impl.domain.model.AuthFailureReason
import io.github.slavikjunior.syncclip.feature.auth.impl.domain.model.AuthResult
import io.github.slavikjunior.syncclip.feature.auth.impl.domain.repository.AuthRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeAuthRepository()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `submit is ignored while password is too short`() = runTest {
        val viewModel = AuthViewModel(repository)
        viewModel.handleIntent(AuthIntent.EmailChanged("user@example.com"))
        viewModel.handleIntent(AuthIntent.PasswordChanged("123"))

        viewModel.handleIntent(AuthIntent.Submit)
        advanceUntilIdle()

        assertEquals(0, repository.signInCalls)
        assertFalse(viewModel.state.value.isSubmitting)
    }

    @Test
    fun `successful sign in clears password and emits authenticated`() = runTest {
        val viewModel = AuthViewModel(repository)
        fillForm(viewModel)

        viewModel.effect.test {
            viewModel.handleIntent(AuthIntent.Submit)
            advanceUntilIdle()

            assertEquals(AuthEffect.Authenticated, awaitItem())
            cancelAndConsumeRemainingEvents()
        }

        assertFalse(viewModel.state.value.isSubmitting)
        assertEquals("", viewModel.state.value.password)
        assertEquals(1, repository.signInCalls)
    }

    @Test
    fun `google sign in emits authenticated and clears busy`() = runTest {
        val viewModel = AuthViewModel(repository)

        viewModel.effect.test {
            viewModel.handleIntent(AuthIntent.GoogleSignIn)
            advanceUntilIdle()

            assertEquals(AuthEffect.Authenticated, awaitItem())
            cancelAndConsumeRemainingEvents()
        }

        assertEquals(1, repository.googleCalls)
        assertFalse(viewModel.state.value.isSigningInWithGoogle)
    }

    @Test
    fun `github sign in emits authenticated and clears busy`() = runTest {
        val viewModel = AuthViewModel(repository)

        viewModel.effect.test {
            viewModel.handleIntent(AuthIntent.GithubSignIn)
            advanceUntilIdle()

            assertEquals(AuthEffect.Authenticated, awaitItem())
            cancelAndConsumeRemainingEvents()
        }

        assertEquals(1, repository.githubCalls)
        assertFalse(viewModel.state.value.isSigningInWithGithub)
    }

    @Test
    fun `google sign in exposes busy state until result`() = runTest {
        val gate = CompletableDeferred<AuthResult>()
        repository.googleHandler = { gate.await() }
        val viewModel = AuthViewModel(repository)
        fillForm(viewModel)

        viewModel.handleIntent(AuthIntent.GoogleSignIn)
        runCurrent()

        assertTrue(viewModel.state.value.isSigningInWithGoogle)
        assertFalse(viewModel.state.value.canSubmit)

        gate.complete(AuthResult.Failure(AuthFailureReason.UNKNOWN))
        advanceUntilIdle()

        assertFalse(viewModel.state.value.isSigningInWithGoogle)
        assertEquals(AuthFailureReason.UNKNOWN, viewModel.state.value.failure)
    }

    @Test
    fun `google cancellation clears busy without form error`() = runTest {
        repository.result = AuthResult.Failure(AuthFailureReason.CANCELLED)
        val viewModel = AuthViewModel(repository)

        viewModel.handleIntent(AuthIntent.GoogleSignIn)
        advanceUntilIdle()

        assertEquals(1, repository.googleCalls)
        assertFalse(viewModel.state.value.isSigningInWithGoogle)
        assertNull(viewModel.state.value.failure)
    }

    @Test
    fun `google sign in is ignored when unsupported`() = runTest {
        val unsupported = FakeAuthRepository(supportsGoogleSignIn = false)
        val viewModel = AuthViewModel(unsupported)

        viewModel.handleIntent(AuthIntent.GoogleSignIn)
        advanceUntilIdle()

        assertEquals(0, unsupported.googleCalls)
        assertFalse(viewModel.state.value.isGoogleSignInAvailable)
    }

    @Test
    fun `failure keeps form and reports reason`() = runTest {
        repository.result = AuthResult.Failure(AuthFailureReason.INVALID_CREDENTIALS)
        val viewModel = AuthViewModel(repository)
        fillForm(viewModel)

        viewModel.effect.test {
            viewModel.handleIntent(AuthIntent.Submit)
            advanceUntilIdle()

            assertEquals(
                AuthEffect.ShowMessage(AuthFailureReason.INVALID_CREDENTIALS),
                awaitItem(),
            )
            cancelAndConsumeRemainingEvents()
        }

        assertEquals(AuthFailureReason.INVALID_CREDENTIALS, viewModel.state.value.failure)
        assertFalse(viewModel.state.value.isSubmitting)
    }

    @Test
    fun `toggle mode switches between sign in and sign up`() = runTest {
        val viewModel = AuthViewModel(repository)
        assertEquals(AuthMode.SIGN_IN, viewModel.state.value.mode)

        viewModel.handleIntent(AuthIntent.ToggleMode)
        assertEquals(AuthMode.SIGN_UP, viewModel.state.value.mode)

        viewModel.handleIntent(AuthIntent.ToggleMode)
        assertEquals(AuthMode.SIGN_IN, viewModel.state.value.mode)
    }

    @Test
    fun `editing email clears previous failure`() = runTest {
        repository.result = AuthResult.Failure(AuthFailureReason.UNKNOWN)
        val viewModel = AuthViewModel(repository)
        fillForm(viewModel)

        viewModel.handleIntent(AuthIntent.Submit)
        advanceUntilIdle()
        assertEquals(AuthFailureReason.UNKNOWN, viewModel.state.value.failure)

        viewModel.handleIntent(AuthIntent.EmailChanged("another@example.com"))

        assertNull(viewModel.state.value.failure)
    }

    private fun fillForm(viewModel: AuthViewModel) {
        viewModel.handleIntent(AuthIntent.EmailChanged("user@example.com"))
        viewModel.handleIntent(AuthIntent.PasswordChanged("password123"))
    }
}

private class FakeAuthRepository(
    override val supportsGoogleSignIn: Boolean = true,
    override val supportsGithubSignIn: Boolean = true,
    var result: AuthResult = AuthResult.Success,
) : AuthRepository {

    var signInCalls: Int = 0

    var googleCalls: Int = 0

    var googleHandler: suspend () -> AuthResult = { result }

    var githubCalls: Int = 0

    var githubHandler: suspend () -> AuthResult = { result }

    override suspend fun signIn(email: String, password: String): AuthResult {
        signInCalls++
        return result
    }

    override suspend fun signUp(email: String, password: String): AuthResult = result

    override suspend fun signInWithGoogle(idToken: String, accessToken: String?): AuthResult = result

    override suspend fun signInWithGoogle(): AuthResult {
        googleCalls++
        return googleHandler()
    }

    override suspend fun signInWithGithub(): AuthResult {
        githubCalls++
        return githubHandler()
    }

    override suspend fun signOut() = Unit

    override suspend fun registerPushToken() = Unit

    override suspend fun joinAsGuest(inviteCode: String): AuthResult = result
}
