package com.primebox.remote

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.primebox.data.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The app's own accounts (Firebase Auth, e-mail + password). Having one is optional; nothing in the app needs it. */
object AccountManager {
    private val _user = MutableStateFlow<FirebaseUser?>(null)
    val user: StateFlow<FirebaseUser?> = _user.asStateFlow()
    private var attached = false

    fun init() {
        if (attached) return
        runCatching {
            val auth = FirebaseAuth.getInstance()
            _user.value = auth.currentUser
            auth.addAuthStateListener { _user.value = it.currentUser }
            attached = true
        }
    }

    suspend fun signIn(email: String, password: String): Result<Unit> = runCatching {
        FirebaseAuth.getInstance().signInWithEmailAndPassword(email.trim(), password).awaitResult()
        Unit
    }

    suspend fun signUp(name: String, email: String, password: String): Result<Unit> = runCatching {
        val auth = FirebaseAuth.getInstance()
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).awaitResult()
        val clean = name.trim()
        if (clean.isNotEmpty()) {
            result.user?.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(clean).build())?.awaitResult()
            if (Store.userName.isBlank()) Store.userName = clean
        }
        _user.value = auth.currentUser
        Unit
    }

    suspend fun resetPassword(email: String): Result<Unit> = runCatching {
        FirebaseAuth.getInstance().sendPasswordResetEmail(email.trim()).awaitResult()
        Unit
    }

    fun signOut() { runCatching { FirebaseAuth.getInstance().signOut() } }

    /** A sentence a person can act on instead of Firebase's raw message. */
    fun message(e: Throwable): String = when (e) {
        is FirebaseAuthWeakPasswordException -> "Choose a stronger password (at least 6 characters)."
        is FirebaseAuthUserCollisionException -> "An account with this e-mail already exists. Sign in instead."
        is FirebaseAuthInvalidUserException -> "No account was found for this e-mail."
        is FirebaseAuthInvalidCredentialsException -> "The e-mail or password is not right."
        is FirebaseNetworkException -> "No connection. Check your internet and try again."
        else -> e.message?.takeIf { it.isNotBlank() } ?: "Something went wrong. Try again."
    }
}
