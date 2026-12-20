package cz.pajinka.a16look

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Minimální launcher: tapeta, dock, šuplík aplikací s rozmazáním okna a nabídka s blurem za dialogem. */
class LauncherActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { A16Theme { Home(window) } }
    }
}

private class App(val label: String, val pkg: String, val icon: ImageBitmap)

private fun loadApps(ctx: Context): List<App> {
    val pm = ctx.packageManager
    val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(q, 0)
        .map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.loadIcon(pm).toBitmap(128, 128).asImageBitmap()) }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Home(window: Window) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE) }
    val apps by produceState(emptyList<App>()) { value = withContext(Dispatchers.IO) { loadApps(ctx) } }
    var dock by remember { mutableStateOf(prefs.getString("dock", "")!!.split(",").filter { it.isNotEmpty() }) }
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf<App?>(null) }

    val blur by animateFloatAsState(if (open) 100f else 0f, label = "blur")
    SideEffect { window.setBackgroundBlurRadius(blur.toInt()) }
    BackHandler { open = false; query = "" }

    fun launch(a: App) {
        ctx.packageManager.getLaunchIntentForPackage(a.pkg)?.let { ctx.startActivity(it); open = false; query = "" }
    }
    fun setDock(l: List<String>) {
        dock = l
        prefs.edit().putString("dock", l.joinToString(",")).apply()
    }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            var dy = 0f
            detectVerticalDragGestures(
                onDragStart = { dy = 0f },
                onVerticalDrag = { _, d -> dy += d },
                onDragEnd = { if (dy < -120) open = true },
            )
        }
    ) {
        val dockApps = dock.mapNotNull { p -> apps.find { it.pkg == p } }.take(5)
        if (dockApps.isEmpty()) {
            Text(
                "Přejeď prstem nahoru",
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp),
                color = Color.White,
            )
        } else {
            Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp)
                    .clip(RoundedCornerShape(36.dp)).background(Color.White.copy(alpha = 0.25f)).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                dockApps.forEach { a ->
                    Image(
                        a.icon, a.label,
                        Modifier.size(56.dp).combinedClickable(onClick = { launch(a) }, onLongClick = { menu = a }),
                    )
                }
            }
        }

        AnimatedVisibility(
            open,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
        ) {
            Column(
                Modifier.fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                    .statusBarsPadding().padding(horizontal = 16.dp)
            ) {
                OutlinedTextField(
                    query, { query = it },
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    placeholder = { Text("Hledat aplikace") },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                )
                LazyVerticalGrid(GridCells.Adaptive(80.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
                    items(apps.filter { it.label.contains(query, ignoreCase = true) }, key = { it.pkg }) { a ->
                        Column(
                            Modifier.combinedClickable(onClick = { launch(a) }, onLongClick = { menu = a }).padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(a.icon, a.label, Modifier.size(56.dp))
                            Text(a.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }

    menu?.let { a ->
        Dialog(onDismissRequest = { menu = null }) {
            val w = (LocalView.current.parent as DialogWindowProvider).window
            SideEffect {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                w.attributes = w.attributes.also { it.blurBehindRadius = 60 }
            }
            Card(shape = RoundedCornerShape(32.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(a.label, Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
                    val inDock = a.pkg in dock
                    TextButton({ setDock(if (inDock) dock - a.pkg else dock + a.pkg); menu = null }) {
                        Text(if (inDock) "Odebrat z docku" else "Přidat do docku")
                    }
                    TextButton({
                        ctx.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        menu = null
                    }) { Text("Info o aplikaci") }
                    TextButton({
                        ctx.startActivity(
                            Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        menu = null
                    }) { Text("Odinstalovat") }
                }
            }
        }
    }
}
