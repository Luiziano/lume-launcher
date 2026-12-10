package com.lume.launcher.ui

import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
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
    val layout = vm.homeLayout
    val editing = vm.editingHome
    // Relógio: atualiza a cada segundo só se algum widget mostra segundos.
    val needSeconds = layout.items.any { it.type == com.lume.launcher.data.WidgetType.CLOCK && (it.variant == 2 || it.variant == 3) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(needSeconds) {
        while (true) {
            now = LocalDateTime.now()
            val ms = System.currentTimeMillis()
            delay(if (needSeconds) 1000 - ms % 1000 else 60_000 - ms % 60_000)
        }
    }
    var usageDialog by remember { mutableStateOf(false) }
    var noteFor by remember { mutableStateOf<String?>(null) }
    val onWall = rememberOnWallpaper()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun startEdit() { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); vm.editingHome = true }

    BackHandler(enabled = editing) { vm.editingHome = false }

    // Rolar os widgets até o fim e continuar puxando para cima abre a gaveta.
    val toDrawer = remember(drawer, enabled, editing) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!enabled || editing || source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y < 0f || drawer.progress > 0f) { drawer.drag(available.y); return available }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!editing && drawer.progress > 0f) { drawer.release(available.y); return available }
                return Velocity.Zero
            }
        }
    }

    val accent = HomeAccents.getOrElse(layout.accent) { Amber }
    CompositionLocalProvider(LocalWidgetLook provides WidgetLook(C.text, C.muted, accent, layout)) {
        Box(
            Modifier.fillMaxSize()
                .background(C.scrim)
                // Dois toques: configurações. Segurar num lugar vazio: editar a tela inicial.
                .pointerInput(editing) {
                    detectTapGestures(
                        onDoubleTap = { if (!editing) vm.screen = Screen.Settings },
                        onLongPress = { if (!editing) startEdit() },
                    )
                }
                .nestedScroll(toDrawer)
                // Arrastar para cima puxa a gaveta junto com o dedo.
                .draggable(
                    state = rememberDraggableState { drawer.drag(it) },
                    orientation = Orientation.Vertical,
                    enabled = enabled && !editing,
                    onDragStopped = { v -> drawer.release(v) }
                )
                // Arrastar para o lado leva para a Rotina.
                .then(
                    if (pager != null) Modifier.draggable(
                        state = rememberDraggableState { pager.drag(it) },
                        orientation = Orientation.Horizontal,
                        enabled = pagerEnabled && !editing,
                        onDragStopped = { v -> pager.release(v) }
                    ) else Modifier
                )
                .systemBarsPadding()
        ) {
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                AnimatedVisibility(editing, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    EditTopBar(vm)
                }
                if (!editing) {
                    Spacer(Modifier.height(8.dp))
                    UpdateBanner(vm)
                    AnimatedVisibility(vm.showSettingsHint, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        Text(
                            "Dica: segure num espaço vazio para montar a sua tela · dois toques abrem as configurações",
                            color = C.text, fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(C.glass)
                                .clickable { vm.dismissSettingsHint() }.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = if (editing) Alignment.TopCenter else when (layout.position) {
                        "topo" -> Alignment.TopCenter; "baixo" -> Alignment.BottomCenter; else -> Alignment.Center
                    }
                ) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
                        WidgetGrid(
                            items = layout.items, gap = listOf(8, 14, 22)[layout.gap].dp, editing = editing, align = layout.align, dense = layout.dense,
                            onMove = { from, to -> vm.updateHome(vm.homeLayout.copy(items = vm.homeLayout.items.moveTo(from, to))) },
                            onRemove = { id -> removeHomeItem(vm, id) },
                            onOptions = { id -> vm.homeSheet = "item:$id" },
                        ) { item ->
                            HomeWidget(
                                item, vm, now, onVoice, onUsage = { usageDialog = true },
                                onEditNote = { noteFor = item.id }, onLongClick = { startEdit() },
                            )
                        }
                        AnimatedVisibility(editing, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                            AddWidgetTile { vm.homeSheet = "galeria" }
                        }
                    }
                }
                if (!editing && layout.showHint) Column(
                    Modifier.fillMaxWidth().clickable { vm.screen = Screen.Drawer }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, null, tint = onWall.copy(alpha = 0.8f))
                    Text("deslize para cima: apps  ·  para o lado: rotina", color = onWall.copy(alpha = 0.8f), fontSize = 12.sp)
                }
            }
        }
        HomeSheets(vm)
    }

    if (usageDialog) UsageDialog(vm) { usageDialog = false }
    noteFor?.let { id ->
        val item = layout.items.firstOrNull { it.id == id }
        if (item == null) noteFor = null
        else NoteDialog(item.text, onDismiss = { noteFor = null }) { t ->
            vm.updateHome(vm.homeLayout.copy(items = vm.homeLayout.items.map { if (it.id == id) it.copy(text = t) else it }))
            noteFor = null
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
