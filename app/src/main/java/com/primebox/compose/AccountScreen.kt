package com.primebox.compose

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.primebox.R
import com.primebox.remote.AccountManager
import kotlinx.coroutines.launch

/**
 * Sign in / create account, on pure black. An account is optional: "Continue without account" always works.
 * When someone is signed in the same page shows who, with Sign out.
 */
@Composable
fun AccountScreen(onClose: () -> Unit) {
    val user by AccountManager.user.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    var creating by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    val accent = MaterialTheme.colorScheme.primary
    val field = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color(0xFF111111), unfocusedContainerColor = Color(0xFF111111),
        focusedBorderColor = accent, unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
        focusedLabelColor = accent, unfocusedLabelColor = Color.White.copy(alpha = 0.6f),
        cursorColor = accent,
        focusedLeadingIconColor = accent, unfocusedLeadingIconColor = Color.White.copy(alpha = 0.6f),
        focusedTrailingIconColor = Color.White.copy(alpha = 0.7f), unfocusedTrailingIconColor = Color.White.copy(alpha = 0.7f)
    )

    fun submit() {
        if (busy) return
        error = null; info = null
        val e = email.trim()
        when {
            creating && name.isBlank() -> { error = "Tell us what to call you."; return }
            !android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches() -> { error = "Enter a valid e-mail."; return }
            password.length < 6 -> { error = "The password needs at least 6 characters."; return }
        }
        busy = true
        focus.clearFocus()
        scope.launch {
            val r = if (creating) AccountManager.signUp(name, e, password) else AccountManager.signIn(e, password)
            busy = false
            r.onFailure { error = AccountManager.message(it) }
            r.onSuccess { onClose() }
        }
    }

    Column(
        Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
        }
        Spacer(Modifier.height(8.dp))
        Image(painterResource(R.drawable.prime_logo), null, Modifier.size(84.dp))
        Spacer(Modifier.height(18.dp))

        if (user != null) {
            val u = user!!
            Text(
                u.displayName?.takeIf { it.isNotBlank() } ?: "Your account",
                color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(u.email.orEmpty(), color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
            Spacer(Modifier.height(36.dp))
            OutlinedButton(
                onClick = { AccountManager.signOut() },
                modifier = Modifier.fillMaxWidth().height(56.dp), shape = CircleShape,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.3f))
            ) { Text("Sign out", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onClose, modifier = Modifier.fillMaxWidth().height(56.dp), shape = CircleShape
            ) { Text("Done", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            return@Column
        }

        AnimatedContent(
            targetState = creating,
            transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) },
            label = "accountTitle"
        ) { isNew ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (isNew) "Create your account" else "Welcome back",
                    color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (isNew) "One account for PrimeBox on every phone." else "Sign in to continue.",
                    color = Color.White.copy(alpha = 0.65f), fontSize = 15.sp, textAlign = TextAlign.Center
                )
            }
        }
        Spacer(Modifier.height(28.dp))

        AnimatedVisibility(creating, enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { -it / 3 }, exit = fadeOut(tween(120))) {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") },
                    leadingIcon = { Icon(Icons.Filled.Person, null) }, shape = RoundedCornerShape(18.dp), colors = field,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
                )
                Spacer(Modifier.height(14.dp))
            }
        }
        OutlinedTextField(
            value = email, onValueChange = { email = it }, singleLine = true, label = { Text("E-mail") },
            leadingIcon = { Icon(Icons.Filled.Email, null) }, shape = RoundedCornerShape(18.dp), colors = field,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = password, onValueChange = { password = it }, singleLine = true, label = { Text("Password") },
            leadingIcon = { Icon(Icons.Filled.Lock, null) },
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Show password")
                }
            },
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            shape = RoundedCornerShape(18.dp), colors = field, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() })
        )

        AnimatedVisibility(error != null || info != null) {
            Text(
                error ?: info.orEmpty(),
                color = if (error != null) Color(0xFFFF6B6B) else Color(0xFF7BE0A0),
                fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp)
            )
        }

        if (!creating) {
            TextButton(
                onClick = {
                    error = null; info = null
                    if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) { error = "Enter your e-mail above first."; return@TextButton }
                    scope.launch {
                        AccountManager.resetPassword(email)
                            .onSuccess { info = "We sent a password reset link to ${email.trim()}." }
                            .onFailure { error = AccountManager.message(it) }
                    }
                },
                modifier = Modifier.align(Alignment.End)
            ) { Text("Forgot password?", color = accent, fontWeight = FontWeight.SemiBold) }
        } else Spacer(Modifier.height(10.dp))

        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { submit() }, enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(58.dp), shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = accent)
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text(if (creating) "Create account" else "Sign in", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
        }
        Spacer(Modifier.height(14.dp))
        TextButton(onClick = { creating = !creating; error = null; info = null }) {
            Text(
                if (creating) "Already have an account? Sign in" else "New here? Create an account",
                color = Color.White, fontWeight = FontWeight.SemiBold
            )
        }
        TextButton(onClick = onClose) {
            Text("Continue without account", color = Color.White.copy(alpha = 0.6f))
        }
        Spacer(Modifier.height(24.dp))
    }
}
