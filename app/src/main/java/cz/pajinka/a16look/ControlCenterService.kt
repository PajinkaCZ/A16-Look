package cz.pajinka.a16look

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread

/** Vlastní ovládací centrum: tenký pruh vpravo nahoře; stažení dolů otevře rozmazaný panel s dlaždicemi. */
class ControlCenterService : Service() {
    private lateinit var wm: WindowManager
    private val owner = Owner()
    private var trigger: View? = null
    private var panel: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("cc", "Ovládací centrum", NotificationManager.IMPORTANCE_MIN))
        val n = Notification.Builder(this, "cc")
            .setContentTitle("Ovládací centrum běží")
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        // Bez oprávnění k překryvu addView selže; radši se vypnout, než nechat běžet prázdnou službu.
        runCatching { addTrigger() }.onFailure { stopSelf() }
    }

    override fun onDestroy() {
        trigger?.let { runCatching { wm.removeView(it) } }
        panel?.let { runCatching { wm.removeView(it) } }
        super.onDestroy()
    }

    private fun addTrigger() {
        val dm = resources.displayMetrics
        var y0 = 0f
        val v = View(this)
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> y0 = e.rawY
                MotionEvent.ACTION_MOVE -> if (panel == null && e.rawY - y0 > 60) showPanel()
            }
            true
        }
        val lp = WindowManager.LayoutParams(
            (dm.widthPixels * 0.4f).toInt(), (24 * dm.density).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.END }
        wm.addView(v, lp)
        trigger = v
    }

    private fun showPanel() {
        val v = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { Panel(this@ControlCenterService, ::hidePanel) }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_BLUR_BEHIND,
            PixelFormat.TRANSLUCENT,
        ).apply { blurBehindRadius = 80 }
        wm.addView(v, lp)
        panel = v
    }

    private fun hidePanel() {
        val v = panel ?: return
        panel = null
        v.post { runCatching { wm.removeView(v) } } // ne uvnitř vlastního kliknutí
    }

    /** Compose v okně mimo Activity potřebuje vlastní lifecycle/saved state/viewmodel store. */
    private class Owner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
        private val reg = LifecycleRegistry(this)
        private val ssc = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = reg
        override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry
        override val viewModelStore = ViewModelStore()

        init {
            ssc.performRestore(null)
            reg.currentState = Lifecycle.State.RESUMED
        }
    }
}

private class Tile(val label: String, val key: String, val apply: (Context, Boolean) -> Unit)

private fun sh(cmd: String) { thread { Shell.run(cmd) } }
private fun onOff(on: Boolean) = if (on) "enable" else "disable"

private var torchOn = false

private fun torch(c: Context, on: Boolean) {
    val cm = c.getSystemService(CameraManager::class.java)
    val id = cm.cameraIdList.firstOrNull {
        cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
    } ?: return
    runCatching { cm.setTorchMode(id, on); torchOn = on }
}

private val tiles = listOf(
    Tile("Wi-Fi", "wifi") { _, on -> sh("svc wifi ${onOff(on)}") },
    Tile("Bluetooth", "bt") { _, on -> sh("svc bluetooth ${onOff(on)}") },
    Tile("Data", "data") { _, on -> sh("svc data ${onOff(on)}") },
    Tile("Letadlo", "air") { _, on -> sh("cmd connectivity airplane-mode ${onOff(on)}") },
    Tile("Baterka", "torch") { c, on -> torch(c, on) },
    Tile("Rotace", "rot") { _, on -> sh("settings put system accelerometer_rotation ${if (on) 1 else 0}") },
    Tile("Nerušit", "dnd") { _, on -> sh("cmd notification set_dnd ${if (on) "on" else "off"}") },
    Tile("Tmavý režim", "night") { _, on -> sh(Commands.night(if (on) "yes" else "no")) },
)

@Composable
private fun Panel(ctx: Context, close: () -> Unit) {
    val state = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(Unit) {
        state.putAll(withContext(Dispatchers.IO) { Commands.parseState(Shell.run(Commands.READ_STATE)) })
        state["torch"] = torchOn
    }
    var bright by remember {
        mutableFloatStateOf(Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
    }
    val am = remember { ctx.getSystemService(AudioManager::class.java) }
    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    var vol by remember { mutableFloatStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol) }

    A16Theme {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.15f))
                .pointerInput(Unit) { detectTapGestures { close() } }
        ) {
            Card(
                Modifier.align(Alignment.TopCenter).padding(start = 16.dp, end = 16.dp, top = 48.dp)
                    .pointerInput(Unit) { detectTapGestures { } }, // klik do panelu ho nezavře
                shape = RoundedCornerShape(36.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    tiles.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { t ->
                                val on = state[t.key] == true
                                Box(
                                    Modifier.weight(1f).height(76.dp)
                                        .clip(RoundedCornerShape(if (on) 24.dp else 32.dp))
                                        .background(
                                            if (on) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceContainerHighest
                                        )
                                        .clickable { state[t.key] = !on; t.apply(ctx, !on) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        t.label, textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                    Text("Jas", style = MaterialTheme.typography.labelMedium)
                    Slider(bright, { bright = it }, onValueChangeFinished = {
                        sh("settings put system screen_brightness_mode 0 ; settings put system screen_brightness ${(bright * 255).toInt().coerceAtLeast(1)}")
                    })
                    Text("Hlasitost", style = MaterialTheme.typography.labelMedium)
                    Slider(vol, { vol = it }, onValueChangeFinished = {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, (vol * maxVol).toInt(), 0)
                    })
                }
            }
        }
    }
}
