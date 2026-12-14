package com.lagradost.cloudstream3.ui.home.primehero

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.utils.UIHelper.colorFromAttribute

/** Material 3 colours taken from the active CloudStream theme, so the hero melts into the page. */
@Composable
internal fun PrimeTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val surface = Color(context.colorFromAttribute(R.attr.primaryBlackBackground))
    val panel = Color(context.colorFromAttribute(R.attr.primaryGrayBackground))
    val text = Color(context.colorFromAttribute(R.attr.textColor))
    val primary = Color(context.colorFromAttribute(R.attr.colorPrimary))
    val base = if (surface.luminance() < 0.5f) darkColorScheme() else lightColorScheme()
    MaterialTheme(
        colorScheme = base.copy(
            primary = primary,
            onPrimary = if (primary.luminance() > 0.5f) Color.Black else Color.White,
            secondaryContainer = primary.copy(alpha = 0.24f).compositeOver(panel),
            onSecondaryContainer = text,
            surface = surface,
            background = surface,
            onSurface = text,
            surfaceContainerHigh = panel,
            surfaceContainerHighest = panel,
        ),
        content = content,
    )
}
