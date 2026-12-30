package org.valhallaos.launcher.lock

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.valhallaos.launcher.ui.Fjord
import org.valhallaos.launcher.ui.Hint
import org.valhallaos.launcher.ui.LockClock
import org.valhallaos.launcher.ui.theme.ValhallaColors
import org.valhallaos.launcher.ui.theme.ValhallaLauncherTheme

/** See [LockScreen]. A, Start, a tap or a swipe up asks Android for the PIN. */
class LockActivity : ComponentActivity() {

    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        open = true
        setShowWhenLocked(true)
        enableEdgeToEdge()
        val game = if (!LockScreen.unlockedOnce(this)) null else getSharedPreferences("library", Context.MODE_PRIVATE)
            .run { getString("launchedTitle", null).takeIf { contains("launched") } }
        setContent {
            ValhallaLauncherTheme { LockPage(game, onUnlock = ::unlock) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        recreate() // another game may be open by now
    }

    /** Woken before Android locked, or unlocked some other way: get out of the way. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        // Just after a restart the lock may take a moment to exist: stay.
        if (!keyguard.isKeyguardLocked && LockScreen.unlockedOnce(this)) return leave()
        WindowCompat.getInsetsController(window, window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    /** Home would uncover Android's lock screen: come back in front of it. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (keyguard.isKeyguardLocked) LockScreen.show(applicationContext)
    }

    override fun onDestroy() {
        if (isFinishing) open = false
        super.onDestroy()
    }

    private fun unlock() {
        if (!keyguard.isKeyguardLocked) return leave()
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = leave()
        })
    }

    @Suppress("DEPRECATION")
    private fun leave() {
        finish()
        overridePendingTransition(0, 0)
    }

    @SuppressLint("RestrictedApi") // false positive on ComponentActivity.dispatchKeyEvent
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = when (event.keyCode) {
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) unlock()
            true
        }
        else -> super.dispatchKeyEvent(event)
    }

    companion object {
        var open = false
            private set
    }
}

@Composable
private fun LockPage(openGame: String?, onUnlock: () -> Unit) {
    BackHandler { } // B does not uncover Android's lock screen
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                var travel = 0f
                detectVerticalDragGestures(
                    onDragStart = { travel = 0f },
                    onDragEnd = { if (travel < -SWIPE.toPx()) onUnlock() },
                ) { _, dy -> travel += dy }
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onUnlock),
    ) {
        Fjord(Color(0xFF4EDAC6))
        Box(Modifier.fillMaxSize().background(SHADE))
        Column(
            Modifier.align(Alignment.CenterStart).padding(start = 64.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LockClock()
            if (openGame != null) {
                Row(
                    Modifier.padding(top = 18.dp).background(ValhallaColors.PanelSelected, CircleShape)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Jogo aberto", color = ValhallaColors.PlayBright, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(openGame, color = ValhallaColors.OnSurface, fontSize = 14.sp, maxLines = 1)
                }
            }
        }
        Text(
            "VALHALLA", color = ValhallaColors.OnSurface.copy(alpha = .7f), fontSize = 14.sp, letterSpacing = 6.sp,
            fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopStart).padding(start = 64.dp, top = 32.dp),
        )
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 28.dp)) {
            Hint("A", "Entrar")
        }
    }
}

private val SWIPE = 48.dp
private val SHADE = Brush.horizontalGradient(0f to Color(0xB3040A16), .6f to Color(0x40040A16), 1f to Color(0x33040A16))
