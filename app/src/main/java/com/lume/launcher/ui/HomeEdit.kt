package com.lume.launcher.ui

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import com.lume.launcher.LumeViewModel
import com.lume.launcher.data.HomeItem
import com.lume.launcher.data.HomeLayout
import com.lume.launcher.data.WidgetType
import kotlin.math.roundToInt

fun <T> List<T>.moveTo(from: Int, to: Int): List<T> {
    if (from == to || from !in indices || to !in indices) return this
    val m = toMutableList(); val x = m.removeAt(from); m.add(to, x); return m
}

fun removeHomeItem(vm: LumeViewModel, id: String) {
    val l = vm.homeLayout
    l.items.firstOrNull { it.id == id }?.let { if (it.type == WidgetType.ANDROID) LumeWidgets.delete(vm.getApplication(), it.widgetId) }
    vm.updateHome(l.copy(items = l.items.filterNot { it.id == id }))
}

private fun updateItem(vm: LumeViewModel, id: String, f: (HomeItem) -> HomeItem) {
    val l = vm.homeLayout
    vm.updateHome(l.copy(items = l.items.map { if (it.id == id) f(it) else it }))
}

/** Widgets que só fazem sentido em largura inteira. */
private val fullOnly = setOf(WidgetType.ASK, WidgetType.ROUTINE, WidgetType.FAVORITES, WidgetType.STATUS, WidgetType.SPACER, WidgetType.ANDROID)

/**
 * Grade de duas colunas: cada widget ocupa meia largura ou a linha inteira.
 * No modo de edição os widgets tremem de leve e podem ser arrastados para trocar de lugar.
 */
@Composable
fun WidgetGrid(
    items: List<HomeItem>, gap: Dp, editing: Boolean,
    onMove: (Int, Int) -> Unit, onRemove: (String) -> Unit, onOptions: (String) -> Unit,
    content: @Composable (HomeItem) -> Unit,
) {
    val bounds = remember { mutableStateMapOf<String, Rect>() }
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragStart by remember { mutableStateOf(Offset.Zero) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val list by rememberUpdatedState(items)
    val move by rememberUpdatedState(onMove)
    val haptic = LocalHapticFeedback.current

    // Monta as linhas: dois widgets de meia largura lado a lado, os inteiros sozinhos.
    val rows = remember(items) {
        val out = mutableListOf<List<HomeItem>>(); var i = 0
        while (i < items.size) {
            val a = items[i]
            if (a.span == 1 && i + 1 < items.size && items[i + 1].span == 1) { out += listOf(a, items[i + 1]); i += 2 }
            else { out += listOf(a); i++ }
        }
        out
    }

    // Posições relativas à própria grade (não mudam quando a tela rola).
    val gridRef = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val cellRefs = remember { HashMap<String, androidx.compose.ui.layout.LayoutCoordinates>() }
    androidx.compose.runtime.LaunchedEffect(items) {
        val ids = items.map { it.id }.toSet()
        bounds.keys.filter { it !in ids }.forEach { bounds.remove(it); cellRefs.remove(it) }
    }
    fun refresh(id: String) {
        val g = gridRef[0] ?: return; val c = cellRefs[id] ?: return
        if (g.isAttached && c.isAttached) bounds[id] = g.localBoundingBoxOf(c, false)
    }
    fun dragTo(id: String, d: Offset) {
        finger += d
        val me = bounds[id] ?: return
        val center = dragStart + finger + Offset(me.width / 2, me.height / 2)
        val target = bounds.entries.firstOrNull { (k, r) -> k != id && r.contains(center) }?.key ?: return
        val from = list.indexOfFirst { it.id == id }; val to = list.indexOfFirst { it.id == target }
        if (from >= 0 && to >= 0) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); move(from, to) }
    }
    Box(
        Modifier.fillMaxWidth()
            .onGloballyPositioned { gridRef[0] = it; cellRefs.keys.toList().forEach(::refresh) }
            // O arrasto fica na grade inteira: o widget pode mudar de linha sem perder o dedo.
            .pointerInput(editing) {
                if (!editing) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val hit = bounds.entries.firstOrNull { it.value.contains(down.position) }?.key
                    if (hit == null) return@awaitEachGesture
                    val start = awaitTouchSlopOrCancellation(down.id) { c, _ -> c.consume() }
                    if (start == null) return@awaitEachGesture
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    dragId = hit; dragStart = bounds[hit]?.topLeft ?: Offset.Zero
                    finger = start.position - down.position
                    drag(start.id) { c -> dragTo(hit, c.positionChange()); c.consume() }
                    dragId = null; finger = Offset.Zero
                }
            }
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { item ->
                        key(item.id) {
                            val w = Modifier.weight(1f)
                            Box(w.onGloballyPositioned { c -> cellRefs[item.id] = c; refresh(item.id) }) {
                                EditableCell(
                                    item = item, editing = editing, dragging = dragId == item.id,
                                    translation = {
                                        if (dragId != item.id) Offset.Zero
                                        else dragStart + finger - (bounds[item.id]?.topLeft ?: dragStart)
                                    },
                                    onRemove = { onRemove(item.id) }, onOptions = { onOptions(item.id) },
                                ) { content(item) }
                            }
                        }
                    }
                    // Meio widget sozinho na linha: guarda o espaço da outra metade.
                    if (row.size == 1 && row[0].span == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun EditableCell(
    item: HomeItem, editing: Boolean, dragging: Boolean, translation: () -> Offset,
    onRemove: () -> Unit, onOptions: () -> Unit,
    content: @Composable () -> Unit,
) {
    val wiggle = rememberInfiniteTransition(label = "wiggle")
    val phase = remember(item.id) { (item.id.hashCode() % 300).toFloat().let { if (it < 0) -it else it } }
    val rot by wiggle.animateFloat(
        -0.7f, 0.7f, infiniteRepeatable(tween(260 + (phase % 60).toInt(), easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "rot"
    )
    val scale by animateFloatAsState(if (dragging) 1.05f else if (editing) 0.95f else 1f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "scale")
    val badge by animateFloatAsState(if (editing && !dragging) 1f else 0f, spring(dampingRatio = 0.55f), label = "badge")

    Box(
        Modifier.zIndex(if (dragging) 10f else 0f)
            .graphicsLayer {
                val t = translation()
                translationX = t.x; translationY = t.y
                scaleX = scale; scaleY = scale
                rotationZ = if (editing && !dragging) rot else 0f
                alpha = if (dragging) 0.92f else 1f
            }
    ) {
        content()
        if (editing) {
            // Camada por cima: no modo de edição o toque é para mexer no widget, não para usá-lo.
            Box(
                Modifier.matchParentSize()
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, Color.White.copy(alpha = if (dragging) 0.8f else 0.35f), RoundedCornerShape(20.dp))
                    .pointerInput(item.id) { detectTapGestures(onTap = { onOptions() }) }
            )
            // Bolinhas: tirar (esquerda) e ajustar (direita).
            Box(
                Modifier.align(Alignment.TopStart).offset((-6).dp, (-6).dp)
                    .graphicsLayer { scaleX = badge; scaleY = badge }
                    .size(26.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(Color(0xFFEF4444))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center
            ) { Text("−", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            Box(
                Modifier.align(Alignment.TopEnd).offset(6.dp, (-6).dp)
                    .graphicsLayer { scaleX = badge; scaleY = badge }
                    .size(26.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(Color.White)
                    .clickable(onClick = onOptions),
                contentAlignment = Alignment.Center
            ) { Text("✎", color = Color.Black, fontSize = 13.sp) }
        }
    }
}

@Composable
fun AddWidgetTile(onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(top = 14.dp).height(64.dp).clip(RoundedCornerShape(20.dp))
            .border(1.5.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.08f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text("＋  Adicionar widget", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun EditTopBar(vm: LumeViewModel) = Column {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Pill("🎨 Aparência") { vm.homeSheet = "aparencia" }
        Pill("＋ Widget") { vm.homeSheet = "galeria" }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.clip(RoundedCornerShape(50)).background(HomeAccents.getOrElse(vm.homeLayout.accent) { Amber })
                .clickable { vm.editingHome = false; vm.homeSheet = null }.padding(horizontal = 18.dp, vertical = 10.dp)
        ) { Text("Concluir", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
    }
    Text(
        "Arraste para mudar de lugar · toque para ajustar · − para tirar",
        color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp)
    )
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(C.glass).border(0.5.dp, C.glassBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp)
    ) { Text(text, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}

// ---------- Painéis do modo de edição ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeSheets(vm: LumeViewModel) {
    val sheet = vm.homeSheet ?: return
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = { vm.homeSheet = null }, sheetState = state, containerColor = C.card) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            when {
                sheet == "galeria" -> Gallery(vm)
                sheet == "android" -> AndroidPicker(vm)
                sheet == "aparencia" -> Appearance(vm)
                sheet.startsWith("item:") -> {
                    val item = vm.homeLayout.items.firstOrNull { it.id == sheet.removePrefix("item:") }
                    if (item == null) vm.homeSheet = null else ItemOptions(vm, item)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Gallery(vm: LumeViewModel) {
    SheetTitle("Adicionar widget", "Toque num widget para colocar na tela")
    val haptic = LocalHapticFeedback.current
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 2) {
        WidgetType.entries.forEach { t ->
            Column(
                Modifier.weight(1f).height(118.dp).clip(RoundedCornerShape(20.dp)).background(C.glass)
                    .border(0.5.dp, C.glassBorder, RoundedCornerShape(20.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (t == WidgetType.ANDROID) vm.homeSheet = "android"
                        else {
                            vm.updateHome(vm.homeLayout.copy(items = vm.homeLayout.items + HomeItem(t)))
                            vm.homeSheet = null; vm.editingHome = true
                        }
                    }
                    .padding(14.dp)
            ) {
                Text(t.emoji, fontSize = 26.sp)
                Spacer(Modifier.weight(1f))
                Text(t.title, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(t.desc, color = C.muted, fontSize = 12.sp, maxLines = 2, lineHeight = 15.sp, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AndroidPicker(vm: LumeViewModel) {
    val ctx = LocalContext.current
    val pm = ctx.packageManager
    val providers = remember { LumeWidgets.providers(ctx) }
    val add = rememberWidgetAdder { id ->
        vm.updateHome(vm.homeLayout.copy(items = vm.homeLayout.items + HomeItem(WidgetType.ANDROID, widgetId = id)))
        vm.homeSheet = null; vm.editingHome = true
    }
    SheetTitle("Widgets de outros apps", "Clima, agenda, música e outros dos seus apps")
    if (providers.isEmpty()) { Text("Nenhum app instalado oferece widgets.", color = C.muted); return }
    val byApp = providers.groupBy { it.provider.packageName }
    byApp.forEach { (pkg, list) ->
        val appName = remember(pkg) { runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg) }
        Text(appName, color = C.accentText, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
        list.forEach { info -> ProviderRow(info) { add(info) } }
    }
}

@Composable
private fun ProviderRow(info: AppWidgetProviderInfo, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val icon = remember(info) {
        runCatching { (info.loadPreviewImage(ctx, 0) ?: info.loadIcon(ctx, 0))?.toBitmap(160, 160)?.asImageBitmap() }.getOrNull()
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(16.dp)).background(C.glass).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Image(icon, null, Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)))
        else Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(C.glassBorder))
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(info.loadLabel(ctx.packageManager), color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val cells = "${((info.minWidth + 30) / 70).coerceAtLeast(1)}×${((info.minHeight + 30) / 70).coerceAtLeast(1)}"
            Text(cells, color = C.muted, fontSize = 12.sp)
        }
        Text("＋", color = C.accentText, fontSize = 22.sp)
    }
}

@Composable
private fun ItemOptions(vm: LumeViewModel, item: HomeItem) {
    SheetTitle("${item.type.emoji}  ${item.type.title}", item.type.desc)
    val i = vm.homeLayout.items.indexOfFirst { it.id == item.id }
    if (item.type !in fullOnly) {
        Label("Largura")
        Segmented(listOf("Metade", "Inteira"), item.span - 1) { v -> updateItem(vm, item.id) { it.copy(span = v + 1) } }
    }
    if (item.type != WidgetType.ASK && item.type != WidgetType.ROUTINE && item.type != WidgetType.STATUS) {
        Label("Altura")
        Segmented(listOf("Baixo", "Normal", "Alto"), item.height) { v -> updateItem(vm, item.id) { it.copy(height = v) } }
    }
    if (item.type.variants.isNotEmpty()) {
        Label("Estilo")
        Segmented(item.type.variants, item.variant.coerceIn(0, item.type.variants.lastIndex)) { v -> updateItem(vm, item.id) { it.copy(variant = v) } }
    }
    Label("Posição")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { vm.updateHome(vm.homeLayout.copy(items = vm.homeLayout.items.moveTo(i, 0))) }, enabled = i > 0) { Text("⤒ Topo") }
        OutlinedButton(onClick = { vm.updateHome(vm.homeLayout.copy(items = vm.homeLayout.items.moveTo(i, i - 1))) }, enabled = i > 0) { Text("↑") }
        OutlinedButton(onClick = { vm.updateHome(vm.homeLayout.copy(items = vm.homeLayout.items.moveTo(i, i + 1))) }, enabled = i < vm.homeLayout.items.lastIndex) { Text("↓") }
        OutlinedButton(onClick = { vm.updateHome(vm.homeLayout.copy(items = vm.homeLayout.items.moveTo(i, vm.homeLayout.items.lastIndex))) }, enabled = i < vm.homeLayout.items.lastIndex) { Text("⤓ Fim") }
    }
    Spacer(Modifier.height(18.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = {
            vm.updateHome(vm.homeLayout.copy(items = vm.homeLayout.items.toMutableList().apply { add(i + 1, item.copy(id = java.util.UUID.randomUUID().toString())) }))
            vm.homeSheet = null
        }, enabled = item.type != WidgetType.ANDROID) { Text("Duplicar") }
        Button(
            onClick = { removeHomeItem(vm, item.id); vm.homeSheet = null },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = Color.White)
        ) { Text("Tirar da tela") }
    }
}

@Composable
private fun Appearance(vm: LumeViewModel) {
    val l = vm.homeLayout
    fun set(f: (HomeLayout) -> HomeLayout) = vm.updateHome(f(vm.homeLayout))
    SheetTitle("Aparência da tela inicial", "As mudanças aparecem na hora")
    Label("Fundo dos widgets")
    val styles = listOf("vidro" to "Vidro", "solido" to "Sólido", "contorno" to "Contorno", "nada" to "Sem fundo")
    Segmented(styles.map { it.second }, styles.indexOfFirst { it.first == l.style }.coerceAtLeast(0)) { v -> set { it.copy(style = styles[v].first) } }
    Label("Cantos")
    Segmented(listOf("Retos", "Arredondados", "Bem redondos"), l.corners) { v -> set { it.copy(corners = v) } }
    Label("Espaço entre widgets")
    Segmented(listOf("Pouco", "Normal", "Muito"), l.gap) { v -> set { it.copy(gap = v) } }
    Label("Posição dos widgets na tela")
    val pos = listOf("topo" to "Em cima", "centro" to "No meio", "baixo" to "Embaixo")
    Segmented(pos.map { it.second }, pos.indexOfFirst { it.first == l.position }.coerceAtLeast(1)) { v -> set { it.copy(position = pos[v].first) } }
    Label("Cor de destaque")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HomeAccents.forEachIndexed { idx, c ->
            val sel by animateFloatAsState(if (l.accent == idx) 1f else 0f, spring(), label = "acc")
            Box(
                Modifier.size(36.dp).graphicsLayer { scaleX = 1f + sel * 0.15f; scaleY = 1f + sel * 0.15f }
                    .clip(CircleShape).background(c).border((sel * 3).dp, C.text, CircleShape).clickable { set { it.copy(accent = idx) } }
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    SwitchRow("Esconder a barra de cima", "Tira hora, bateria e notificações do topo. Deslize do topo para ver por um instante.", l.hideStatusBar) { v -> set { it.copy(hideStatusBar = v) } }
    SwitchRow("Mostrar dica embaixo", "“deslize para cima: apps”", l.showHint) { v -> set { it.copy(showHint = v) } }
    Spacer(Modifier.height(14.dp))
    var confirm by remember { mutableStateOf(false) }
    TextButton(onClick = { confirm = true }) { Text("Voltar à tela padrão", color = Warn) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Voltar à tela padrão?") },
        text = { Text("Os widgets voltam para a arrumação original.") },
        confirmButton = { TextButton(onClick = {
            vm.homeLayout.items.filter { it.type == WidgetType.ANDROID }.forEach { LumeWidgets.delete(vm.getApplication(), it.widgetId) }
            vm.updateHome(HomeLayout.DEFAULT); confirm = false
        }) { Text("Voltar") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun SheetTitle(title: String, sub: String) {
    Text(title, color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text(sub, color = C.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp, bottom = 14.dp))
}

@Composable
private fun Label(t: String) =
    Text(t, color = C.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))

/** Botões lado a lado com uma "pílula" que desliza até a opção escolhida. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var width by remember { mutableStateOf(0) }
    val pos by animateFloatAsState(selected.toFloat(), spring(dampingRatio = 0.75f, stiffness = 600f), label = "seg")
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(14.dp)).background(C.glass)
            .onGloballyPositioned { width = it.size.width }
    ) {
        if (width > 0) {
            val seg = width / options.size.toFloat()
            Box(
                Modifier.offset { IntOffset((pos * seg).roundToInt(), 0) }.width(with(androidx.compose.ui.platform.LocalDensity.current) { seg.toDp() })
                    .height(42.dp).padding(3.dp).clip(RoundedCornerShape(11.dp)).background(C.accentText)
            )
        }
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, o ->
                Box(
                    Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(11.dp))
                        .clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(i) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(o, color = if (i == selected) C.card else C.text, fontSize = 13.sp, fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(sub, color = C.muted, fontSize = 12.sp)
        }
        Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = C.accentText))
    }
}

@Composable
fun NoteDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var t by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nota rápida") },
        text = {
            OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), placeholder = { Text("Escreva um lembrete…") }, minLines = 3, keyboardOptions = KeyboardOptions.Default)
        },
        confirmButton = { TextButton(onClick = { onSave(t.trim()) }) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
