@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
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
private const val PHASE_CARD = 1
private const val PHASE_WELCOME = 2
private const val PHASE_ADULT = 3
private const val PHASE_HOME = 4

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
                    760,
                    easing = androidx.compose.animation.core.CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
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
                        val sc = 0.88f + 0.12f * p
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
                        phase = PHASE_CARD
                    },
                    onCardDone = { phase = PHASE_WELCOME },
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
    onCardDone: () -> Unit,
    onWelcomeDone: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        AnimatedContent(
            targetState = phase.coerceAtMost(PHASE_WELCOME),
            transitionSpec = { fadeIn(tween(600, delayMillis = 150)) togetherWith fadeOut(tween(400)) },
            label = "stage"
        ) { shown ->
            when (shown) {
                PHASE_NAME -> NamePage(name, onNameChange, onContinue)
                PHASE_CARD -> ProfileCardPage(name, onDone = onCardDone)
                else -> WelcomePage(name, running = phase == PHASE_WELCOME, onDone = onWelcomeDone)
            }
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
    val context = androidx.compose.ui.platform.LocalContext.current
    // the page grows into place the way a details page opens: a spring from slightly smaller, fading in
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        grow.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 380f))
    }
    var photo by remember { mutableStateOf(Store.profilePhoto) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val file = java.io.File(context.filesDir, "profile_${System.currentTimeMillis()}.jpg")
            val ok = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { out -> input.copyTo(out) }
                }
            }.isSuccess
            if (ok) {
                if (photo.isNotBlank()) java.io.File(photo).delete()
                Store.profilePhoto = file.absolutePath
                photo = file.absolutePath
            }
        }
    }
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBarsIgnoringVisibility).windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBarsIgnoringVisibility).imePadding()
            .padding(horizontal = 24.dp)
            .graphicsLayer {
                val p = grow.value
                alpha = p.coerceIn(0f, 1f)
                val sc = 0.86f + 0.14f * p
                scaleX = sc; scaleY = sc
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "Set up your profile",
            style = MaterialTheme.typography.displaySmall.copy(
                fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = (-0.8).sp
            ),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Your name and photo stay on this device, only to greet you.",
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(36.dp))
        Box(
            Modifier.size(132.dp)
                .clip(CircleShape)
                .background(scheme.surfaceContainerHigh)
                .clickable { picker.launch("image/*") },
            contentAlignment = Alignment.Center
        ) {
            if (photo.isNotBlank() && java.io.File(photo).exists()) {
                coil.compose.AsyncImage(
                    model = java.io.File(photo),
                    contentDescription = "Profile photo",
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Filled.Person, contentDescription = "Add profile photo",
                    modifier = Modifier.size(64.dp), tint = scheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            if (photo.isBlank()) "Tap to add a photo" else "Tap to change",
            style = MaterialTheme.typography.labelLarge,
            color = scheme.primary,
            modifier = Modifier.clip(CircleShape).clickable { picker.launch("image/*") }
                .padding(horizontal = 12.dp, vertical = 6.dp)
        )
        Spacer(Modifier.height(28.dp))
        Row(
            Modifier.fillMaxWidth().height(56.dp).clip(CircleShape)
                .background(scheme.surfaceContainerHigh).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Person, contentDescription = null, tint = scheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (name.isEmpty()) Text(
                    "Your name", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant
                )
                androidx.compose.foundation.text.BasicTextField(
                    value = name, onValueChange = onNameChange, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onContinue() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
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

// ----------------------------------------------------------------------------------------- 3D card

/**
 * The member card: it swings in from the side in 3D, then keeps a slow, gentle tilt with a light sheen
 * sliding across it. After a moment (or a tap) the welcome follows.
 */
@Composable
private fun ProfileCardPage(name: String, onDone: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val density = androidx.compose.ui.platform.LocalDensity.current
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 70f))
    }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(3200)
        onDone()
    }
    val idle = rememberInfiniteTransition(label = "cardIdle")
    val sway by idle.animateFloat(
        -1f, 1f,
        infiniteRepeatable(tween(2600, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse),
        label = "sway"
    )
    val sheen by idle.animateFloat(
        -0.4f, 1.4f,
        infiniteRepeatable(tween(2800, easing = androidx.compose.animation.core.LinearEasing), RepeatMode.Restart),
        label = "sheen"
    )
    val photo = remember { Store.profilePhoto }
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBarsIgnoringVisibility).windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBarsIgnoringVisibility)
            .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { onDone() }
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1.586f)
                .graphicsLayer {
                    val e = enter.value
                    cameraDistance = 14f * density.density
                    rotationY = (1f - e) * -100f + sway * 11f * e
                    rotationX = sway * -5f * e
                    alpha = (e * 2f).coerceIn(0f, 1f)
                    val sc = 0.8f + 0.2f * e
                    scaleX = sc; scaleY = sc
                    shadowElevation = 28f
                    shape = RoundedCornerShape(28.dp)
                    clip = true
                }
                .background(
                    Brush.linearGradient(
                        listOf(scheme.primary, scheme.tertiary, scheme.primaryContainer)
                    )
                )
                .drawWithContent {
                    drawContent()
                    // a soft diagonal band of light that travels across the card
                    val x = size.width * sheen
                    drawRect(
                        Brush.linearGradient(
                            0f to Color.Transparent,
                            0.5f to Color.White.copy(alpha = 0.22f),
                            1f to Color.Transparent,
                            start = Offset(x - size.width * 0.25f, 0f),
                            end = Offset(x + size.width * 0.05f, size.height)
                        )
                    )
                }
                .padding(22.dp)
        ) {
            Row(Modifier.align(Alignment.TopStart), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(com.primebox.R.drawable.prime_logo),
                    contentDescription = null, modifier = Modifier.size(30.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "PrimeBox", color = scheme.onPrimary,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                )
            }
            Row(Modifier.align(Alignment.BottomStart), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(68.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (photo.isNotBlank() && java.io.File(photo).exists()) {
                        coil.compose.AsyncImage(
                            model = java.io.File(photo), contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Filled.Person, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(36.dp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        name, color = scheme.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Member", color = scheme.onPrimary.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(
            "Your PrimeBox card",
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.graphicsLayer { alpha = enter.value.coerceIn(0f, 1f) }
        )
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
        Modifier.fillMaxSize().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBarsIgnoringVisibility).windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBarsIgnoringVisibility).padding(horizontal = 24.dp),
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
