package com.dculus.vesper.feature.onboarding

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dculus.vesper.core.analytics.Analytics
import com.dculus.vesper.core.analytics.AnalyticsEvents
import com.dculus.vesper.core.analytics.NoAnalytics
import com.dculus.vesper.core.data.repository.SettingsRepository
import com.dculus.vesper.core.sync.AuthFailure
import com.dculus.vesper.core.sync.AuthRepository
import com.dculus.vesper.core.sync.AuthResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

internal enum class AuthMode { SignIn, CreateAccount }

/** What is wrong, shown inline. The wording lives in `strings.xml`. */
internal enum class AuthError(
    val slot: ErrorSlot,
) {
    InvalidEmail(ErrorSlot.Email),
    EmailFirst(ErrorSlot.Email),
    ShortPassword(ErrorSlot.Password),
    WrongCredentials(ErrorSlot.Password),
    EmailInUse(ErrorSlot.Email),
    Network(ErrorSlot.General),
    NoGoogleAccount(ErrorSlot.General),
    Other(ErrorSlot.General),
}

/** Where an error is shown: under a field, or as a line of its own for failures that blame neither. */
internal enum class ErrorSlot { Email, Password, General }

internal data class SignInUiState(
    val mode: AuthMode = AuthMode.SignIn,
    val email: String = "",
    val password: String = "",
    val error: AuthError? = null,
    val busy: Boolean = false,
)

internal sealed interface SignInEvent {
    /** Signed in, created, or skipped: move on to permissions. */
    data object Done : SignInEvent

    data class ResetSent(
        val email: String,
    ) : SignInEvent
}

private val EMAIL_PATTERN = Regex("""\S+@\S+\.\S+""")
internal const val MIN_PASSWORD_LENGTH = 6
internal const val CREATE_ACCOUNT_ARG = "createAccount"
private const val METHOD_EMAIL = "email"
private const val METHOD_EMAIL_NEW = "email_new"
private const val METHOD_GOOGLE = "google"

@Suppress("TooManyFunctions") // one per form action, plus the auth and analytics helpers
@HiltViewModel
class SignInViewModel
    @Inject
    constructor(
        private val auth: AuthRepository,
        private val settings: SettingsRepository,
        // Holds the SignIn route arguments: `createAccount` picks the starting mode, also after process death.
        savedState: SavedStateHandle = SavedStateHandle(),
        private val analytics: Analytics = NoAnalytics,
    ) : ViewModel() {
        private val mutableState =
            MutableStateFlow(
                SignInUiState(
                    mode =
                        if (savedState.get<Boolean>(CREATE_ACCOUNT_ARG) == true) {
                            AuthMode.CreateAccount
                        } else {
                            AuthMode.SignIn
                        },
                ),
            )
        internal val state: StateFlow<SignInUiState> = mutableState.asStateFlow()

        private val eventChannel = Channel<SignInEvent>(Channel.BUFFERED)
        internal val events: Flow<SignInEvent> = eventChannel.receiveAsFlow()

        internal fun onEmailChange(value: String) = mutableState.update { it.copy(email = value, error = null) }

        internal fun onPasswordChange(value: String) = mutableState.update { it.copy(password = value, error = null) }

        internal fun toggleMode() =
            mutableState.update {
                it.copy(
                    mode = if (it.mode == AuthMode.SignIn) AuthMode.CreateAccount else AuthMode.SignIn,
                    error = null,
                )
            }

        internal fun submit() {
            val current = mutableState.value
            if (current.busy) return
            val error =
                when {
                    !EMAIL_PATTERN.matches(current.email) -> AuthError.InvalidEmail
                    current.password.length < MIN_PASSWORD_LENGTH -> AuthError.ShortPassword
                    else -> null
                }
            if (error != null) {
                mutableState.update { it.copy(error = error) }
                return
            }
            val method = if (current.mode == AuthMode.CreateAccount) METHOD_EMAIL_NEW else METHOD_EMAIL
            launchAuth(method) {
                when (current.mode) {
                    AuthMode.SignIn -> auth.signInWithEmail(current.email, current.password)
                    AuthMode.CreateAccount -> auth.createAccount(current.email, current.password)
                }
            }
        }

        /** [activityContext] is only used while the account picker is open; it is not kept. */
        internal fun continueWithGoogle(activityContext: Context) {
            if (mutableState.value.busy) return
            launchAuth(METHOD_GOOGLE) { auth.signInWithGoogle(activityContext) }
        }

        internal fun forgotPassword() {
            val current = mutableState.value
            if (current.busy) return
            if (!current.email.contains('@')) {
                mutableState.update { it.copy(error = AuthError.EmailFirst) }
                return
            }
            viewModelScope.launch {
                mutableState.update { it.copy(busy = true, error = null) }
                val result = attempt { auth.sendPasswordReset(current.email) }
                mutableState.update { it.copy(busy = false, error = (result as? AuthResult.Failure)?.toError()) }
                if (result is AuthResult.Success) eventChannel.send(SignInEvent.ResetSent(current.email))
            }
        }

        /** "Continue without an account": remembers the choice and moves on. */
        internal fun skip() {
            if (mutableState.value.busy) return
            viewModelScope.launch {
                mutableState.update { it.copy(busy = true, error = null) }
                if (storeSkipped(true)) {
                    analytics.track(AnalyticsEvents.ACCOUNT_SKIPPED)
                    eventChannel.send(SignInEvent.Done)
                } else {
                    mutableState.update { it.copy(error = AuthError.Other) }
                }
                mutableState.update { it.copy(busy = false) }
            }
        }

        /** [method] is only for analytics: [METHOD_EMAIL], [METHOD_EMAIL_NEW] or [METHOD_GOOGLE]. */
        private fun launchAuth(
            method: String,
            call: suspend () -> AuthResult,
        ) {
            viewModelScope.launch {
                mutableState.update { it.copy(busy = true, error = null) }
                val result = attempt(call)
                if (result is AuthResult.Cancelled) {
                    // The user closed the account picker: stay on the screen without an error.
                    mutableState.update { it.copy(busy = false) }
                    return@launch
                }
                val error =
                    when {
                        result is AuthResult.Failure -> result.toError()
                        !storeSkipped(false) -> AuthError.Other
                        else -> null
                    }
                trackAuth(method, result, error)
                if (error == null) eventChannel.send(SignInEvent.Done)
                mutableState.update { it.copy(busy = false, error = error) }
            }
        }

        private fun trackAuth(
            method: String,
            result: AuthResult,
            error: AuthError?,
        ) {
            val props = mapOf(AnalyticsEvents.Props.METHOD to method)
            when {
                error != null -> {
                    analytics.track(
                        AnalyticsEvents.AUTH_FAILED,
                        props + (AnalyticsEvents.Props.REASON to ((result as? AuthResult.Failure)?.reason ?: error)),
                    )
                }

                method == METHOD_EMAIL_NEW -> {
                    analytics.track(AnalyticsEvents.SIGNUP_COMPLETED, props)
                }

                else -> {
                    analytics.track(AnalyticsEvents.SIGNIN_COMPLETED, props)
                }
            }
        }

        @Suppress("TooGenericExceptionCaught")
        private suspend fun storeSkipped(skipped: Boolean): Boolean =
            try {
                settings.setAccountSkipped(skipped)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Could not store accountSkipped")
                false
            }

        @Suppress("TooGenericExceptionCaught")
        private suspend fun attempt(call: suspend () -> AuthResult): AuthResult =
            try {
                call()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Auth call failed")
                AuthResult.Failure(AuthFailure.Other)
            }

        private fun AuthResult.Failure.toError(): AuthError =
            when (reason) {
                AuthFailure.InvalidCredentials -> AuthError.WrongCredentials
                AuthFailure.InvalidEmail -> AuthError.InvalidEmail
                AuthFailure.EmailInUse -> AuthError.EmailInUse
                AuthFailure.WeakPassword -> AuthError.ShortPassword
                AuthFailure.Network -> AuthError.Network
                AuthFailure.NoGoogleAccount -> AuthError.NoGoogleAccount
                AuthFailure.Other -> AuthError.Other
            }
    }
