@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.primebox.data.Store
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------
// First run:
//   1. a Material 3 page asking for a user name
//   2. "Welcome to PrimeBox, <name>" fades, scales and un-blurs in line by line (the way Apple devices say hello)
//   3. a dialog with the app logo asks whether adult mode should be on or off
//   4. the real app rises from the bottom of the screen on a bouncy spring
// Once finished it never shows again (Store.onboarded); the app then opens straight to Home.
// ---------------------------------------------------------------------------

private const val PHASE_NAME = 0
private const val PHASE_WELCOME = 1
private const val PHASE_ADULT = 2
private const val PHASE_HOME = 3

@Composable
fun OnboardingHost(content: @Composable () -> Unit) {
    val alreadyDone = remember { Store.onboarded }
    if (alreadyDone) {
        content()
        return
    }

    var phase by rememberSaveable { mutableIntStateOf(PHASE_NAME) }
    var name by rememberSaveable { mutableStateOf(Store.userName) }
    val reduce = LocalReduceMotion.current
    // 0 = onboarding visible, 1 = app fully shown (an iOS-like unlock: the old page lifts away
    // and fades while the app eases in from slightly smaller; one smooth curve, no overshoot)
    val unlock = remember { Animatable(0f) }
    var stageGone by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(phase) {
        if (phase == PHASE_HOME) {
            // let the dialog finish closing and the first frames of the app settle
            kotlinx.coroutines.delay(90)
            if (reduce) unlock.snapTo(1f)
            else unlock.animateTo(
                1f,
                androidx.compose.animation.core.tween(
                    620,
                    easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                )
            )
            stageGone = true
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val heightPx = with(LocalDensity.current) { maxHeight.toPx() }

        // the app is composed as soon as the welcome starts, so it is already loaded when it appears;
        // until the unlock starts it waits off-screen so it cannot catch touches
        if (phase >= PHASE_WELCOME) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = unlock.value
                        translationY = if (phase == PHASE_HOME) 0f else heightPx
                        alpha = ((p - 0.12f) / 0.7f).coerceIn(0f, 1f)
                        val sc = 0.93f + 0.07f * p
                        scaleX = sc
                        scaleY = sc
                    }
                    .background(MaterialTheme.colorScheme.surface)
            ) { content() }
        }

        if (!stageGone) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = unlock.value
                        alpha = (1f - p * 1.7f).coerceIn(0f, 1f)
                        val sc = 1f + 0.05f * p
                        scaleX = sc
                        scaleY = sc
                        translationY = -p * 0.06f * heightPx
                    }
            ) {
                OnboardingStage(
                    phase = phase,
                    name = name,
                    onNameChange = { name = it.take(24) },
                    onContinue = {
                        Store.userName = name
                        phase = PHASE_WELCOME
                    },
                    onWelcomeDone = { phase = PHASE_ADULT }
                )
            }
        }
    }

    if (phase == PHASE_ADULT) {
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            icon = {
                Image(
                    painter = painterResource(com.primebox.R.drawable.prime_logo),
                    contentDescription = null,
                    modifier = Modifier.size(64.dp)
                )
            },
            containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerHigh),
            title = {
                GlassWindowBlur()
                Text("Adult mode", fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "Turn it on to also see titles marked as adult (18+). Leave it off to keep them hidden. " +
                        "You can change this any time in Settings.",
                    textAlign = TextAlign.Center
                )
            },
            confirmButton = {
                Button(onClick = {
                    Store.adultMode = true
                    Store.onboarded = true
                    phase = PHASE_HOME
                }) { Text("Turn on") }
            },
            dismissButton = {
                TextButton(onClick = {
                    Store.adultMode = false
                    Store.onboarded = true
                    phase = PHASE_HOME
                }) { Text("Keep off") }
            }
        )
    }
}

// ------------------------------------------------------------------------------------------ stage

@Composable
private fun OnboardingStage(
    phase: Int,
    name: String,
    onNameChange: (String) -> Unit,
    onContinue: () -> Unit,
    onWelcomeDone: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        DriftingShapes()
        AnimatedContent(
            targetState = phase == PHASE_NAME,
            transitionSpec = { fadeIn(tween(600, delayMillis = 150)) togetherWith fadeOut(tween(400)) },
            label = "stage"
        ) { askingName ->
            if (askingName) NamePage(name, onNameChange, onContinue)
            else WelcomePage(name, running = phase == PHASE_WELCOME, onDone = onWelcomeDone)
        }
    }
}

/** Big tonal Material 3 shapes that drift and turn slowly behind the page. */
@Composable
private fun DriftingShapes() {
    val t = rememberInfiniteTransition(label = "drift")
    val turn by t.animateFloat(0f, 360f, infiniteRepeatable(tween(60000, easing = LinearEasing)), label = "turn")
    val sway by t.animateFloat(
        -14f, 14f,
        infiniteRepeatable(tween(7000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "sway"
    )
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 80.dp, y = (-60 + sway).dp)
                .size(260.dp)
                .graphicsLayer { rotationZ = turn }
                .background(scheme.primaryContainer.copy(alpha = 0.55f), BadgeShape.Cookie12.asShape())
        )
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-90).dp, y = (90 - sway).dp)
                .size(300.dp)
                .graphicsLayer { rotationZ = -turn }
                .background(scheme.tertiaryContainer.copy(alpha = 0.5f), BadgeShape.Clover4.asShape())
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = (-40).dp, y = (-120 + sway).dp)
                .size(90.dp)
                .graphicsLayer { rotationZ = turn * 2 }
                .background(scheme.secondaryContainer.copy(alpha = 0.7f), BadgeShape.Sunny.asShape())
        )
    }
}

// ---------------------------------------------------------------------------------------- name page

@Composable
private fun NamePage(name: String, onNameChange: (String) -> Unit, onContinue: () -> Unit) {
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 200f)) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(112.dp)
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                    rotationZ = (1f - pop.value) * -60f
                }
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, BadgeShape.Cookie9.asShape()),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(com.primebox.R.drawable.prime_logo),
                contentDescription = "PrimeBox",
                modifier = Modifier.size(68.dp)
            )
        }
        Spacer(Modifier.height(28.dp))
        Text(
            "What should we call you?",
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp, letterSpacing = (-0.8).sp),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Your name is only stored on this device, to greet you.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(32.dp))
        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            label = { Text("Your name") },
            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(50),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onContinue() }),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onContinue,
            enabled = name.isNotBlank(),
            shape = CircleShape,
            contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
            modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)
        ) {
            Text("Continue", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
        }
    }
}

// -------------------------------------------------------------------------------------- welcome page

/** One line of the welcome: fades in while it grows from a little smaller and un-blurs. */
private fun Modifier.arrive(progress: Float): Modifier = this
    .blur(((1f - progress) * 26f).dp, BlurredEdgeTreatment.Unbounded)
    .graphicsLayer {
        alpha = progress.coerceIn(0f, 1f)
        val s = 0.9f + 0.1f * progress
        scaleX = s
        scaleY = s
        translationY = (1f - progress) * 18.dp.toPx()
    }

@Composable
private fun WelcomePage(name: String, running: Boolean, onDone: () -> Unit) {
    val reduce = LocalReduceMotion.current
    val line1 = remember { Animatable(0f) }
    val line2 = remember { Animatable(0f) }
    val line3 = remember { Animatable(0f) }

    LaunchedEffect(running) {
        if (!running) {
            line1.snapTo(1f); line2.snapTo(1f); line3.snapTo(1f)
            return@LaunchedEffect
        }
        val spec = tween<Float>(if (reduce) 1 else 1100, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))
        delay(350)
        line1.animateTo(1f, spec)
        delay(250)
        line2.animateTo(1f, spec)
        delay(250)
        line3.animateTo(1f, spec)
        delay(1300)
        onDone()
    }

    // a soft light travelling across the app name
    val t = rememberInfiniteTransition(label = "sheen")
    val sweep by t.animateFloat(
        -400f, 900f,
        infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep"
    )
    val scheme = MaterialTheme.colorScheme
    val nameBrush = Brush.linearGradient(
        colors = listOf(scheme.primary, scheme.tertiary, scheme.primary, scheme.secondary, scheme.primary),
        start = Offset(sweep, 0f),
        end = Offset(sweep + 700f, 120f),
        tileMode = TileMode.Mirror
    )

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "Welcome to",
            style = MaterialTheme.typography.headlineMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.arrive(line1.value)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "PrimeBox",
            style = MaterialTheme.typography.displayMedium.copy(brush = nameBrush, fontSize = 52.sp),
            fontWeight = FontWeight.Black,
            modifier = Modifier.arrive(line2.value)
        )
        Spacer(Modifier.height(18.dp))
        Text(
            name,
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = scheme.onSurface,
            modifier = Modifier.arrive(line3.value)
        )
    }
}
