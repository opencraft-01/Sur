package com.primebox

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.primebox.compose.PrimeBoxRoot
import com.primebox.compose.PrimeBoxTheme
import com.primebox.data.Store

/** Single activity host. Every screen is a Jetpack Compose destination styled with Material 3. */
class MainActivity : androidx.appcompat.app.AppCompatActivity() {

    private var downX = 0f
    private var downY = 0f

    /** Every tap anywhere in the app becomes a log line, with the screen it happened on. */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        runCatching {
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y }
                android.view.MotionEvent.ACTION_UP -> {
                    val d = resources.displayMetrics.density
                    val moved = Math.hypot((ev.x - downX).toDouble(), (ev.y - downY).toDouble()) / d
                    val x = (ev.x / d).toInt()
                    val y = (ev.y / d).toInt()
                    if (moved < 12) com.primebox.data.DevLog.log("TAP", "tap ($x,$y)dp on ${com.primebox.data.DevLog.screen}")
                    else com.primebox.data.DevLog.log("TAP", "swipe ${(ev.x - downX).toInt()},${(ev.y - downY).toInt()}px on ${com.primebox.data.DevLog.screen}")
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    /** Home button / gesture while a film plays: Android < 12 needs this to open the popup (12+ auto-enters). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) {
            com.primebox.compose.Pip.enter(this)
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.primebox.compose.Pip.inPip = isInPictureInPictureMode
        com.primebox.data.DevLog.log("PIP", if (isInPictureInPictureMode) "popup window on" else "popup window off")
    }

    override fun onResume() {
        super.onResume()
        com.lagradost.cloudstream3.CloudStreamApp.setActivity(this)
        com.primebox.compose.RefreshPrefs.apply(this)
        com.primebox.data.DevLog.log("APP", "app in foreground")
    }

    override fun onPause() {
        com.primebox.data.DevLog.log("APP", "app paused / background")
        com.lagradost.cloudstream3.CloudStreamApp.setActivity(null)
        super.onPause()
    }

    /** A shared https link: keep the id for the navigation root to open. */
    private fun handleDeepLink(intent: android.content.Intent?) {
        if (intent?.getBooleanExtra(DownloadService.EXTRA_OPEN_DOWNLOADS, false) == true) {
            intent.removeExtra(DownloadService.EXTRA_OPEN_DOWNLOADS)
            com.primebox.compose.DownloadToast.openRequest = true
        }
        // a reminder notification carries the link as an extra, not as the intent data
        val fromExtra = intent?.getStringExtra("primebox_deeplink")
        if (!fromExtra.isNullOrBlank()) {
            com.primebox.data.DeepLink.idFrom(fromExtra)?.let {
                com.primebox.data.DevLog.log("LINK", "opened from a reminder -> id=$it")
                com.primebox.data.DeepLink.pendingId = it
            }
            return
        }
        val url = intent?.dataString ?: return
        val id = com.primebox.data.DeepLink.idFrom(url) ?: return
        com.primebox.data.DevLog.log("LINK", "opened from " + url.take(80) + " -> id=" + id)
        com.primebox.data.DeepLink.pendingId = id
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    /** Full-screen: the status bar and the navigation bar stay hidden (a swipe from the edge shows them for a moment). */
    private fun hideSystemBars() {
        val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // every fresh launch plays the logo flight, even when Android kept the process alive from last time;
        // only a recreation (rotation, theme change) skips it
        if (savedInstanceState == null) com.primebox.compose.SplashGate.played = false
        handleDeepLink(intent)
        Store.init(this)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 77)
        }
        enableEdgeToEdge()
        hideSystemBars()
        com.primebox.compose.RefreshPrefs.apply(this)
        // our own overlay already shows the same logo on the first frame, so the system splash steps aside at once
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { it.remove() }
        }

        setContent {
            var themeMode by remember { mutableIntStateOf(Store.themeMode) }
            var dynamicColor by remember { mutableStateOf(Store.dynamicColor) }
            val dark = when (themeMode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }

            // keep status / navigation bar icons readable when the in-app theme differs from the system one
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { dark }
                )
                onDispose { }
            }

            PrimeBoxTheme(darkTheme = dark, dynamicColor = dynamicColor) {
                androidx.compose.runtime.CompositionLocalProvider(
                    com.primebox.compose.LocalGlassMode provides
                        com.primebox.compose.rememberAdaptiveGlassMode(com.primebox.compose.rememberAccessibleGlassMode(com.primebox.compose.GlassPrefs.mode)),
                    com.primebox.compose.LocalReduceMotion provides com.primebox.compose.rememberReduceMotion(),
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                        androidx.compose.ui.platform.LocalDensity.current.density,
                        androidx.compose.ui.platform.LocalDensity.current.fontScale * com.primebox.compose.TextPrefs.scale
                    )
                ) {
                // the splash: the system shows the logo on plain white / black; the same logo is drawn here on
                // the first frame, holds while the app comes up, then flies into the top bar's logo
                val flight = com.primebox.compose.rememberLogoFlightState()
                androidx.compose.runtime.CompositionLocalProvider(com.primebox.compose.LocalLogoFlight provides flight) {
                com.primebox.compose.SplashLogoFlight(
                    state = flight,
                    logoSize = 132.dp,
                    holdMillis = 700L,
                    splashColor = if (dark) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White,
                    logo = {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(R.drawable.prime_logo),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit
                        )
                    }
                ) {
                com.primebox.compose.RefreshPowerNotice()
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    com.primebox.compose.OnboardingHost {
                        PrimeBoxRoot(
                            themeMode = themeMode,
                            onThemeChange = {
                                Store.themeMode = it
                                themeMode = it
                            },
                            dynamicColor = dynamicColor,
                            onDynamicColorChange = {
                                Store.dynamicColor = it
                                dynamicColor = it
                            }
                        )
                    }
                }
                }
                }
                }
            }
        }
    }
}
