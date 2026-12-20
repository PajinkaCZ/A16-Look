package cz.pajinka.a16look

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

private val seeds = listOf("6750A4", "1A73E8", "0B8043", "D93025", "F9AB00", "E91E63", "00897B", "5F6368")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { A16Theme { Surface(Modifier.fillMaxSize()) { Screen() } } }
    }
}

@Composable
fun A16Theme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx),
        shapes = Shapes(
            small = RoundedCornerShape(16.dp),
            medium = RoundedCornerShape(24.dp),
            large = RoundedCornerShape(32.dp),
        ),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Screen() {
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(Shell.ready()) }
    var log by remember { mutableStateOf("") }
    var seed by remember { mutableStateOf(seeds[1]) }
    var style by remember { mutableStateOf("EXPRESSIVE") }
    var anim by remember { mutableFloatStateOf(1f) }
    var font by remember { mutableFloatStateOf(1f) }

    DisposableEffect(Unit) {
        val l = Shizuku.OnRequestPermissionResultListener { _, _ -> ready = Shell.ready() }
        runCatching { Shizuku.addRequestPermissionResultListener(l) }
        onDispose { runCatching { Shizuku.removeRequestPermissionResultListener(l) } }
    }

    fun exec(cmd: String) {
        thread { log = Shell.run(cmd).ifBlank { "OK" } }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { Text("A16 Look", style = MaterialTheme.typography.displaySmall) }

        item {
            Card(shape = RoundedCornerShape(32.dp)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (ready) "Shizuku běží, oprávnění uděleno" else "Shizuku není připojené", style = MaterialTheme.typography.titleMedium)
                    if (!ready) Button(onClick = {
                        runCatching { if (Shizuku.pingBinder()) Shizuku.requestPermission(0) }
                        ready = Shell.ready()
                    }) { Text("Udělit oprávnění") }
                }
            }
        }

        item {
            Button(
                onClick = {
                    exec(listOf(Commands.palette(seed, "EXPRESSIVE"), Commands.blur(true)).joinToString(" ; "))
                    style = "EXPRESSIVE"
                },
                enabled = ready,
                modifier = Modifier.fillMaxWidth().height(64.dp),
            ) { Text("Použít styl Android 16", style = MaterialTheme.typography.titleMedium) }
        }

        item {
            OutlinedButton(
                onClick = { ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Nastavit launcher A16 Look jako domovský") }
        }

        item {
            Section("Ovládací centrum (stažení z pravého horního rohu)") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(enabled = ready, onClick = {
                        thread {
                            log = Shell.run(Commands.grantOverlay(ctx.packageName)).ifBlank { "OK" }
                            ctx.startForegroundService(Intent(ctx, ControlCenterService::class.java))
                        }
                    }) { Text("Zapnout") }
                    OutlinedButton(onClick = { ctx.stopService(Intent(ctx, ControlCenterService::class.java)) }) { Text("Vypnout") }
                }
            }
        }

        item {
            Section("Barva") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    seeds.forEach { hex ->
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF000000 or hex.toLong(16)))
                                .clickable(enabled = ready) { seed = hex; exec(Commands.palette(hex, style)) }
                        )
                    }
                }
            }
        }

        item {
            Section("Styl palety") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Commands.styles.forEach { s ->
                        FilterChip(selected = style == s, enabled = ready, onClick = { style = s; exec(Commands.palette(seed, s)) }, label = { Text(s) })
                    }
                }
            }
        }

        item {
            Section("Režim") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to "Auto", "no" to "Světlý", "yes" to "Tmavý").forEach { (m, label) ->
                        AssistChip(enabled = ready, onClick = { exec(Commands.night(m)) }, label = { Text(label) })
                    }
                }
            }
        }

        item {
            Section("Tvar ikon") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Commands.iconShapes.forEach { s ->
                        AssistChip(enabled = ready, onClick = { exec(Commands.iconShape(s)) }, label = { Text(s) })
                    }
                }
            }
        }

        item {
            Section("Rychlost animací ×${"%.2f".format(anim)}") {
                Slider(anim, { anim = it }, valueRange = 0.5f..1.5f, enabled = ready,
                    onValueChangeFinished = { exec(Commands.animations((anim * 20).toInt() / 20f)) })
            }
        }

        item {
            Section("Velikost písma ×${"%.2f".format(font)}") {
                Slider(font, { font = it }, valueRange = 0.85f..1.3f, enabled = ready,
                    onValueChangeFinished = { exec(Commands.fontScale((font * 20).toInt() / 20f)) })
            }
        }

        item {
            OutlinedButton(onClick = { exec(Commands.RESET_ALL); anim = 1f; font = 1f }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                Text("Vrátit vše do původního stavu")
            }
        }

        if (log.isNotBlank()) item { Text(log, style = MaterialTheme.typography.bodySmall) }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
