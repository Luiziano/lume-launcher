package com.lume.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.lume.launcher.data.Apps
import com.lume.launcher.data.Usage
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ptBR = Locale("pt", "BR")

@Composable
fun HomeScreen(
    vm: LumeViewModel, onVoice: () -> Unit, drawer: DrawerDrag, enabled: Boolean = true,
    pager: DrawerDrag? = null, pagerEnabled: Boolean = true,
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    var usageDialog by remember { mutableStateOf(false) }
    val onWall = rememberOnWallpaper()

    Box(
        Modifier.fillMaxSize()
            .background(C.scrim)
            // Dois toques em qualquer lugar vazio da tela abrem as configurações.
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { vm.screen = Screen.Settings }) }
            // Arrastar para cima puxa a gaveta junto com o dedo.
            .draggable(
                state = rememberDraggableState { drawer.drag(it) },
                orientation = Orientation.Vertical,
                enabled = enabled,
                onDragStopped = { v -> drawer.release(v) }
            )
            // Arrastar para o lado leva para a Rotina.
            .then(
                if (pager != null) Modifier.draggable(
                    state = rememberDraggableState { pager.drag(it) },
                    orientation = Orientation.Horizontal,
                    enabled = pagerEnabled,
                    onDragStopped = { v -> pager.release(v) }
                ) else Modifier
            )
            .systemBarsPadding()
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
            Spacer(Modifier.height(12.dp))
            UpdateBanner(vm)
            AnimatedVisibility(vm.showSettingsHint, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Text(
                    "Dica: toque duas vezes na tela para abrir as configurações",
                    color = C.text, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(C.glass)
                        .clickable { vm.dismissSettingsHint() }.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }

            Spacer(Modifier.weight(0.35f))

            // Relógio grande, como na tela de bloqueio do iPhone.
            Text(
                now.format(DateTimeFormatter.ofPattern("HH:mm")),
                color = onWall, fontSize = 80.sp, fontWeight = FontWeight.Light,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Text(
                now.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", ptBR)),
                color = onWall.copy(alpha = 0.85f), fontSize = 16.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            Spacer(Modifier.height(36.dp))

            // Dois widgets quadrados lado a lado.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                GreetingWidget(now, vm.firstName, Modifier.weight(1f))
                UsageWidget(vm, Modifier.weight(1f)) { usageDialog = true }
            }
            Spacer(Modifier.height(14.dp))
            NextRoutinePill(vm, now)

            Spacer(Modifier.weight(1f))

            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                    .background(C.glass)
                    .border(0.5.dp, C.glassBorder, RoundedCornerShape(26.dp))
                    .clickable { vm.newChat(); vm.screen = Screen.Chat }
                    .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(Amber))
                Spacer(Modifier.width(10.dp))
                Text("Pergunte à Lume", color = C.muted, fontSize = 15.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = onVoice) { Icon(MicIcon, "Falar", tint = C.text) }
            }
            Column(
                Modifier.fillMaxWidth().clickable { vm.screen = Screen.Drawer }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.KeyboardArrowUp, null, tint = onWall.copy(alpha = 0.8f))
                Text("deslize para cima: apps  ·  para o lado: rotina", color = onWall.copy(alpha = 0.8f), fontSize = 12.sp)
            }
        }
    }

    if (usageDialog) UsageDialog(vm) { usageDialog = false }
}

@Composable
private fun Widget(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier.aspectRatio(1f).clip(shape).background(C.glass).border(0.5.dp, C.glassBorder, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        content = content
    )
}

@Composable
private fun GreetingWidget(now: LocalDateTime, name: String?, modifier: Modifier) {
    val h = now.hour
    val greet = when (h) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" }
    val night = h !in 5..17
    Widget(modifier) {
        Text(if (night) "🌙" else if (h < 12) "🌤️" else "☀️", fontSize = 28.sp)
        Spacer(Modifier.weight(1f))
        Text(greet, color = C.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp)
        Text(name ?: "Tenha um ótimo dia", color = C.muted, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
private fun UsageWidget(vm: LumeViewModel, modifier: Modifier, onClick: () -> Unit) {
    Widget(modifier, onClick = onClick) {
        Text("Hoje", color = C.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        val s = vm.usage
        if (!vm.hasUsageAccess) {
            Spacer(Modifier.weight(1f))
            Text("Tempo de tela", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
            Text("Toque para ativar", color = C.accentText, fontSize = 13.sp)
            return@Widget
        }
        Text(
            if (s == null) "…" else Usage.format(s.today),
            color = C.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.weight(1f))
        val days = s?.days ?: List(7) { 0L }
        val max = (days.maxOrNull() ?: 0L).coerceAtLeast(1L)
        Row(
            Modifier.fillMaxWidth().height(40.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            days.forEachIndexed { i, d ->
                Box(
                    Modifier.weight(1f)
                        .fillMaxHeight((d.toFloat() / max).coerceIn(0.08f, 1f))
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (i == days.lastIndex) Amber else C.text.copy(alpha = 0.22f))
                )
            }
        }
    }
}

@Composable
private fun UsageDialog(vm: LumeViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val s = vm.usage
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tempo de tela") },
        text = {
            Column {
                if (!vm.hasUsageAccess) {
                    Text("Permita o acesso ao uso para ver quanto tempo você passa no celular. Os dados ficam só no aparelho.")
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Apareceu “Acesso negado”? Toque aqui: Informações do app → ⋮ → Permitir configurações restritas. Depois toque em Permitir acesso de novo.",
                        color = C.accentText, fontSize = 13.sp, lineHeight = 18.sp,
                        modifier = Modifier.clickable { Apps.openInfo(ctx, ctx.packageName) }
                    )
                } else if (s == null) {
                    Text("Calculando…")
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        Stat("Hoje", Usage.format(s.today), Modifier.weight(1f))
                        Stat("Ontem", Usage.format(s.yesterday), Modifier.weight(1f))
                        Stat("Semana", Usage.format(s.week), Modifier.weight(1f))
                    }
                    if (s.yesterday > 0) {
                        val diff = ((s.today - s.yesterday) * 100 / s.yesterday).toInt()
                        Text(
                            if (diff <= 0) "${-diff}% a menos que ontem até agora. Continue assim!"
                            else "$diff% a mais que ontem. Que tal uma pausa?",
                            color = if (diff <= 0) Success else Warn, fontSize = 13.sp,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                    if (s.top.isNotEmpty()) {
                        Text("Mais usados hoje", fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                        s.top.forEach { (label, ms) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text(label, modifier = Modifier.weight(1f), maxLines = 1)
                                Text(Usage.format(ms), color = C.muted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!vm.hasUsageAccess) Button(onClick = { Usage.openSettings(ctx); onDismiss() }) { Text("Permitir acesso") }
            else TextButton(onClick = onDismiss) { Text("Fechar") }
        },
        dismissButton = {
            if (!vm.hasUsageAccess) TextButton(onClick = onDismiss) { Text("Agora não") }
        }
    )
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(label, color = C.muted, fontSize = 12.sp)
    }
}

@Composable
private fun UpdateBanner(vm: LumeViewModel) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(20.dp)
    when (val u = vm.update) {
        is UpdateState.Available -> Row(
            Modifier.fillMaxWidth().clip(shape).background(C.glass).border(0.5.dp, C.glassBorder, shape)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Nova versão ${u.release.version}", color = C.accentText, fontWeight = FontWeight.Medium)
                Text("Toque para atualizar a Lume", fontSize = 12.sp, color = C.muted)
            }
            Button(onClick = { vm.startUpdate(ctx) }) { Text("Atualizar") }
        }
        is UpdateState.Downloading -> Column(
            Modifier.fillMaxWidth().clip(shape).background(C.glass).border(0.5.dp, C.glassBorder, shape).padding(16.dp)
        ) {
            Text("Baixando versão ${u.release.version}… ${(u.progress * 100).toInt()}%", color = C.text)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { u.progress }, modifier = Modifier.fillMaxWidth())
        }
        UpdateState.Idle -> Unit
    }
}
