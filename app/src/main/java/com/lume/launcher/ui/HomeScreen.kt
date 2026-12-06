package com.lume.launcher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import com.lume.launcher.UpdateState
import com.lume.launcher.data.AppEntry
import com.lume.launcher.data.Apps
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ptBR = Locale("pt", "BR")

@Composable
fun HomeScreen(vm: LumeViewModel, onVoice: () -> Unit) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    var drag by remember { mutableStateOf(0f) }
    val favApps = vm.favorites.mapNotNull { k -> vm.apps.find { it.key == k } }

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = { if (drag < -120f) vm.screen = Screen.Drawer },
                    onVerticalDrag = { _, d -> drag += d }
                )
            }
            .systemBarsPadding()
            .padding(horizontal = 28.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
            UpdateBanner(vm)
            Spacer(Modifier.height(40.dp))
            Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), fontSize = 80.sp, fontWeight = FontWeight.Thin, color = Color.White)
            Text(
                now.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", ptBR)).replaceFirstChar { it.uppercase() },
                fontSize = 18.sp, color = Color.White.copy(alpha = 0.85f)
            )
            Text(
                greeting(now.hour) + (vm.firstName?.let { ", $it" } ?: ""),
                fontSize = 16.sp, color = Amber.copy(alpha = 0.9f), modifier = Modifier.padding(top = 6.dp)
            )

            Spacer(Modifier.weight(1f))

            if (favApps.isEmpty()) {
                Text(
                    "Deslize para cima para ver seus apps.\nSegure um app para fixá-lo aqui.",
                    fontSize = 14.sp, color = Color.White.copy(alpha = 0.55f)
                )
            } else {
                favApps.forEach { FavoriteItem(vm, it) }
            }

            Spacer(Modifier.weight(1f))

            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable { vm.screen = Screen.Chat }
                    .padding(start = 20.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(Amber))
                Spacer(Modifier.width(12.dp))
                Text("Pergunte à Lume…", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                IconButton(onClick = onVoice) { Icon(MicIcon, "Falar", tint = Color.White) }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.screen = Screen.Settings }) {
                    Icon(Icons.Default.Settings, "Configurações", tint = Color.White.copy(alpha = 0.7f))
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { vm.screen = Screen.Drawer }) {
                    Icon(Icons.Default.KeyboardArrowUp, null, tint = Color.White.copy(alpha = 0.8f))
                    Text("Apps", color = Color.White.copy(alpha = 0.8f))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteItem(vm: LumeViewModel, app: AppEntry) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(onClick = { Apps.launch(ctx, app) }, onLongClick = { menu = true })
                .padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(app.icon, null, Modifier.size(30.dp))
            Spacer(Modifier.width(16.dp))
            Text(app.label, fontSize = 24.sp, fontWeight = FontWeight.Light, color = Color.White)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Remover da tela inicial") }, onClick = { vm.toggleFavorite(app); menu = false })
            DropdownMenuItem(text = { Text("Informações do app") }, onClick = { Apps.openInfo(ctx, app.pkg); menu = false })
        }
    }
}

@Composable
private fun UpdateBanner(vm: LumeViewModel) {
    val ctx = LocalContext.current
    when (val u = vm.update) {
        is UpdateState.Available -> Row(
            Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(16.dp))
                .background(Panel.copy(alpha = 0.9f)).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Nova versão ${u.release.version}", color = Amber, fontWeight = FontWeight.Medium)
                Text("Toque para atualizar a Lume", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
            }
            Button(onClick = { vm.startUpdate(ctx) }) { Text("Atualizar") }
        }
        is UpdateState.Downloading -> Column(
            Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(16.dp))
                .background(Panel.copy(alpha = 0.9f)).padding(16.dp)
        ) {
            Text("Baixando versão ${u.release.version}… ${(u.progress * 100).toInt()}%", color = Color.White)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { u.progress }, modifier = Modifier.fillMaxWidth())
        }
        UpdateState.Idle -> Unit
    }
}

private fun greeting(hour: Int) = when (hour) {
    in 5..11 -> "Bom dia"
    in 12..17 -> "Boa tarde"
    else -> "Boa noite"
}
