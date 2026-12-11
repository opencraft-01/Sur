package com.primebox.compose

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/** Survives leaving Home (Settings, Profile): coming back, the menu is still open. */
object ProfileMenu {
    var open by androidx.compose.runtime.mutableStateOf(false)
    /** true from the first tap until the closing animation has fully finished (the top-bar photo stays hidden meanwhile) */
    var visible by androidx.compose.runtime.mutableStateOf(false)
    /** the open animation finished: a re-created popup then starts fully open instead of growing again */
    var landed = false
}

/**
 * The small menu that grows out of the profile photo in the top bar (Mochy-style: spring grow, staggered rows).
 * The photo glides to the left corner while the name slides in from the right, then the rows arrive one by one.
 */
@Composable
fun ProfilePopup(
    open: Boolean,
    anchor: Rect,
    photoPath: String,
    name: String,
    isAdmin: Boolean,
    onDismiss: () -> Unit,
    onProfile: () -> Unit,
    onSettings: () -> Unit,
    onSources: () -> Unit,
    onClosed: () -> Unit = {},
) {
    val startOpen = open && ProfileMenu.landed
    val p = remember { Animatable(if (startOpen) 1f else 0f) }
    val q = remember { Animatable(if (startOpen) 1f else 0f) }
    val rows = if (isAdmin) 3 else 2
    val r = remember { List(3) { Animatable(if (startOpen) 1f else 0f) } }
    LaunchedEffect(open) {
        if (open) {
            p.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 300f))
            ProfileMenu.landed = true
        } else {
            ProfileMenu.landed = false
            // reverse order: the rows leave first, the photo and the name glide back, then the card shrinks into the photo
            coroutineScope {
                launch { r.forEachIndexed { i, a -> launch { delay((2 - i) * 40L); a.animateTo(0f, tween(130, easing = FastOutSlowInEasing)) } } }
                launch { delay(70); q.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 420f)) }
                launch { delay(170); p.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 380f)) }
            }
            p.snapTo(0f)
            onClosed()
        }
    }
    LaunchedEffect(open) {
        if (open) { delay(90); q.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 260f)) }
    }
    for (i in 0 until 3) LaunchedEffect(open, i) {
        if (open) { delay(170L + i * 70L); r[i].animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 300f)) }
    }
    if (!open && p.value <= 0.002f) return
    BackHandler(open) { onDismiss() }

    val density = LocalDensity.current
    val cardW = 292.dp
    val cardH = (12 + 64 + 8 + 56 * rows + 12).dp
    val avatar = 44.dp
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val pc = p.value.coerceAtLeast(0f)

    Box(Modifier.fillMaxSize()) {
        // dim
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = (pc.coerceAtMost(1f)) * 0.38f }
                .background(androidx.compose.ui.graphics.Color.Black)
                .then(
                    if (open) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() }
                    else Modifier
                )
        )
        val x = (anchor.right - with(density) { cardW.toPx() }).toInt()
        val y = anchor.top.toInt()
        Box(Modifier.offset { IntOffset(x, y) }.size(cardW, cardH)) {
            // the card body: grows out of the photo's corner
            Box(
                Modifier.matchParentSizeCompat()
                    .graphicsLayer {
                        val sx = lerp(avatar.toPx() / cardW.toPx(), 1f, pc)
                        val sy = lerp(avatar.toPx() / cardH.toPx(), 1f, pc)
                        scaleX = sx; scaleY = sy
                        transformOrigin = TransformOrigin(1f, 0f)
                        alpha = (pc * 3f).coerceIn(0f, 1f)
                    }
                    .clip(RoundedCornerShape(lerp(60f, 28f, pc.coerceIn(0f, 1f)).dp))
                    .background(surface)
            )
            // the photo: starts exactly where the top-bar photo is, glides to the left corner
            val qv = q.value
            val startX = cardW - avatar
            val avatarSize = lerp(avatar.value, 52f, qv).dp
            Box(
                Modifier
                    .offset(lerp(startX.value, 12f, qv).dp, lerp(0f, 12f, qv).dp)
                    .size(avatarSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                if (photoPath.isNotBlank() && File(photoPath).exists()) {
                    coil.compose.AsyncImage(
                        model = File(photoPath), contentDescription = null,
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Filled.Person, contentDescription = null)
                }
            }
            // the name arrives from the right
            Box(
                Modifier.offset(12.dp + 52.dp + 14.dp, 12.dp).height(52.dp).width(cardW - 12.dp - 52.dp - 14.dp - 14.dp)
                    .graphicsLayer {
                        alpha = qv.coerceIn(0f, 1f) * pc.coerceIn(0f, 1f)
                        translationX = (1f - qv) * 90.dp.toPx()
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    name.ifBlank { "PrimeBox" },
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            // rows, one by one
            var idx = 0
            @Composable
            fun Row_(icon: ImageVector, label: String, onClick: () -> Unit) {
                val rv = r[idx].value
                val top = 12 + 64 + 8 + 56 * idx
                idx++
                Row(
                    Modifier.offset(8.dp, top.dp).width(cardW - 16.dp).height(56.dp)
                        .graphicsLayer {
                            alpha = rv.coerceIn(0f, 1f) * pc.coerceIn(0f, 1f)
                            translationY = (1f - rv) * 16.dp.toPx()
                            val s = 0.94f + 0.06f * rv.coerceAtMost(1.1f)
                            scaleX = s; scaleY = s
                        }
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(enabled = open) { onClick() }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp)) }
                    Text(
                        label, modifier = Modifier.weight(1f).padding(start = 14.dp),
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface
                    )
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row_(Icons.Filled.Person, "Profile", onProfile)
            Row_(Icons.Filled.Settings, "Settings", onSettings)
            if (isAdmin) Row_(Icons.Filled.Layers, "Sources", onSources)
        }
    }
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.fillMaxSize()
