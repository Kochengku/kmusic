package com.kmusic.app.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.PowerManager
import android.os.Build
import android.provider.Settings.canDrawOverlays
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.media3.common.Player
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kmusic.app.MainActivity
import com.kmusic.app.app
import com.kmusic.app.ui.IslandPill
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Android 8.0 keeps answering "no" for a while after the permission is given; there, only trying tells. */
fun canFloat(context: Context): Boolean = canDrawOverlays(context) || Build.VERSION.SDK_INT == 26 && runCatching {
    val windows = context.applicationContext.getSystemService(WindowManager::class.java)
    val probe = View(context.applicationContext)
    val flags = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE
    windows.addView(probe, LayoutParams(1, 1, LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT))
    windows.removeViewImmediate(probe)
}.isSuccess

/**
 * The floating pill over other apps. It exists only while music plays, the app is in the
 * background, the screen is on and the user has allowed it; otherwise no window is kept.
 */
class Island(private val service: Context, private val player: Player, private val scope: CoroutineScope) {
    private enum class Want { SHOW, FADE, HIDE }

    private val app = service.app
    private val windows = service.getSystemService(WindowManager::class.java)
    private val watcher = PlayerWatcher().apply { attach(player) }
    private val screenOn = MutableStateFlow(service.getSystemService(PowerManager::class.java).isInteractive)
    private val dismissedFor = MutableStateFlow(false)
    private var window: Window? = null

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn.value = intent.action == Intent.ACTION_SCREEN_ON
        }
    }

    init {
        service.registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
        scope.launch {
            combine(app.prefs, app.visible, screenOn, watcher.state, dismissedFor) { prefs, visible, on, state, dismissed ->
                when {
                    prefs?.island != true || visible || !on || dismissed || state.track == null -> Want.HIDE
                    state.playing -> Want.SHOW
                    else -> Want.FADE
                }
            }.distinctUntilChanged().collectLatest {
                when (it) {
                    Want.SHOW -> show()
                    Want.FADE -> { delay(20_000); hide() } // paused: stay long enough to press play again
                    Want.HIDE -> hide()
                }
            }
        }
        // Closing the pill lasts until the app is opened again.
        scope.launch { app.visible.collectLatest { if (it) dismissedFor.value = false } }
    }

    private fun show() {
        window?.let { it.shown.targetState = true; return } // caught while fading out
        if (!canFloat(service)) return
        window = Window().also { it.open() }
    }

    private suspend fun hide() {
        val w = window ?: return
        w.shown.targetState = false
        delay(260)
        w.close()
        window = null
    }

    fun release() {
        service.unregisterReceiver(screen)
        window?.close()
        window = null
    }

    private inner class Window : LifecycleOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry get() = saved.savedStateRegistry
        val shown = MutableTransitionState(false)
        private var expanded by mutableStateOf(false)
        private val view = ComposeView(service)

        fun open() {
            saved.performRestore(null)
            view.setViewTreeLifecycleOwner(this)
            view.setViewTreeSavedStateRegistryOwner(this)
            view.setContent {
                IslandPill(
                    states = watcher.state, prefs = app.prefs, position = { player.currentPosition },
                    shown = shown, expanded = expanded, onExpand = { expanded = it },
                    onToggle = { player.toggle() }, onNext = { player.seekToNext() }, onPrevious = { player.seekToPrevious() },
                    onClose = { dismissedFor.value = true },
                    onOpen = {
                        service.startActivity(Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                )
            }
            // Not focusable and only as large as the pill: touches elsewhere reach the app below.
            val params = LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                title = "KmusicIsland"
            }
            registry.currentState = Lifecycle.State.RESUMED
            windows.addView(view, params)
            shown.targetState = true
        }

        fun close() {
            registry.currentState = Lifecycle.State.DESTROYED
            windows.removeViewImmediate(view)
        }
    }
}
