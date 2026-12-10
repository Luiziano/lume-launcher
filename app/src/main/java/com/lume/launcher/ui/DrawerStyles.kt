package com.lume.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.data.AppCategory
import com.lume.launcher.data.AppEntry
import com.lume.launcher.data.DrawerLook
import com.lume.launcher.data.LaunchStat
import kotlinx.coroutines.launch

// ---------- Organização (ordem e grupos) ----------

private fun letterOf(a: AppEntry): String =
    norm(a.label).firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' }?.toString() ?: "#"

private fun sorted(apps: List<AppEntry>, look: DrawerLook, stats: Map<String, LaunchStat>): List<AppEntry> =
    if (look.sort == "uso") apps.sortedWith(compareByDescending<AppEntry> { stats[it.key]?.count ?: 0 }.thenBy { norm(it.label) })
    else apps.sortedBy { norm(it.label) }

/** Seções da lista: título ("" = sem título) e os apps de cada uma. */
private fun sections(apps: List<AppEntry>, look: DrawerLook, stats: Map<String, LaunchStat>): List<Pair<String, List<AppEntry>>> {
    val list = sorted(apps, look, stats)
    return when (look.group) {
        "letra" -> list.groupBy(::letterOf).toList().sortedBy { (l, _) -> if (l == "#") "~" else l }
        "categoria" -> {
            val by = list.groupBy { it.category }
            AppCategory.ORDER.mapNotNull { c -> by[c]?.takeIf { it.isNotEmpty() }?.let { c to it } }
        }
        else -> listOf("" to list)
    }
}

private val DrawerLook.gap: Float get() = listOf(0.55f, 1f, 1.55f)[spacing]
private fun DrawerLook.icon(small: Int, mid: Int, big: Int): Dp = listOf(small, mid, big)[iconSize].dp

@Composable
private fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        title, color = C.accentText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp,
        modifier = modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp)
    )
}

// ---------- 1. Essential List ----------

@Composable
fun EssentialList(
    apps: List<AppEntry>, look: DrawerLook, stats: Map<String, LaunchStat>,
    drawer: DrawerDrag, onApp: (AppEntry) -> Unit, modifier: Modifier = Modifier,
    /** "plain" (texto limpo), "cards" (um cartão por app, com tempo de uso) ou "detailed" (com detalhes embaixo do nome). */
    variant: String = "plain", usage: Map<String, Long> = emptyMap(),
) {
    val secs = remember(apps, look, stats) { sections(apps, look, stats) }
    val listCards = look.listCards && variant == "plain"
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Posição de cada título na lista, para as letras do lado pularem direto.
    val headerAt = remember(secs, listCards) {
        var i = 0
        secs.associate { (h, list) -> val at = i; i += (if (h.isNotEmpty()) 1 else 0) + (if (listCards) 1 else list.size); h to at }
    }
    val letters = remember(secs) { if (look.group == "letra") secs.map { it.first } else emptyList() }
    var bubble by remember { mutableStateOf<String?>(null) }

    Box(modifier.fillMaxWidth()) {
        LazyColumn(
            state = state, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 8.dp, end = if (letters.size > 3) (if (look.curve) 58.dp else 34.dp) else 8.dp, top = 6.dp, bottom = 28.dp),
        ) {
            var n = 0
            secs.forEach { (h, list) ->
                if (h.isNotEmpty()) item(key = "h|$h") { SectionHeader(h, Modifier.animateItem()) }
                if (listCards) {
                    val idx = n++
                    item(key = "card|$h") {
                        Box(Modifier.animateItem()) {
                            Cascade(idx, drawer) {
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp).clip(RoundedCornerShape(22.dp))
                                        .background(C.card.copy(alpha = if (C.dark) 0.72f else 0.92f))
                                ) {
                                    list.forEachIndexed { i, app ->
                                        ListRow(app, look, chevron = true) { onApp(app) }
                                        if (i < list.lastIndex) Box(
                                            Modifier.fillMaxWidth().padding(start = if (look.listIcons) look.icon(28, 36, 46) + 32.dp else 16.dp)
                                                .height(0.5.dp).background(C.muted.copy(alpha = 0.3f))
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else list.forEach { app ->
                    val idx = n++
                    item(key = "$h|${app.key}") {
                        Box(Modifier.animateItem()) {
                            Cascade(idx, drawer) {
                                when (variant) {
                                    "cards" -> Box(
                                        Modifier.padding(horizontal = 4.dp, vertical = (3 * look.gap).dp).clip(RoundedCornerShape(20.dp))
                                            .background(C.card.copy(alpha = if (C.dark) 0.78f else 0.94f))
                                    ) {
                                        ListRow(app, look, trailing = usage[app.pkg]?.takeIf { it >= 60_000 }?.let { com.lume.launcher.data.Usage.format(it) }) { onApp(app) }
                                    }
                                    "detailed" -> ListRow(app, look, subtitle = detail(app, stats[app.key])) { onApp(app) }
                                    else -> ListRow(app, look) { onApp(app) }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (letters.size > 3) {
            Scrubber(
                letters, Modifier.align(Alignment.CenterEnd).padding(end = 4.dp), curve = look.curve,
                onActive = { bubble = it },
                onPick = { l -> headerAt[l]?.let { scope.launch { state.scrollToItem(it) } } },
            )
        }
        // Letra grande no meio enquanto o dedo corre pelas letras.
        AnimatedVisibility(
            visible = bubble != null, modifier = Modifier.align(Alignment.Center),
            enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = 900f), initialScale = 0.6f) + fadeIn(),
            exit = scaleOut(targetScale = 0.8f) + fadeOut(),
        ) {
            Box(Modifier.size(86.dp).clip(CircleShape).background(Amber), contentAlignment = Alignment.Center) {
                Text(bubble ?: "", color = Color(0xFF1A1300), fontSize = 40.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListRow(
    app: AppEntry, look: DrawerLook, chevron: Boolean = false,
    subtitle: String? = null, trailing: String? = null, onClick: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(horizontal = 16.dp, vertical = (11 * look.gap).dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (look.listIcons) {
                Image(app.icon, null, Modifier.size(look.icon(28, 36, 46)))
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    app.label, color = C.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontSize = (listOf(16, 19, 22)[look.iconSize] - if (chevron || subtitle != null) 1 else 0).sp,
                    fontWeight = if (look.listIcons || subtitle != null) FontWeight.Normal else FontWeight.Light,
                )
                if (subtitle != null) Text(subtitle, color = C.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (trailing != null) Text(trailing, color = C.muted, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
            if (chevron) Text("›", color = C.muted, fontSize = 22.sp)
        }
        AppMenu(app, menu) { menu = false }
    }
}

/** Letras na lateral: tocar ou arrastar o dedo pula para a letra. */
@Composable
private fun Scrubber(letters: List<String>, modifier: Modifier, curve: Boolean = false, onActive: (String?) -> Unit, onPick: (String) -> Unit) {
    val haptic = LocalHapticFeedback.current
    var height by remember { mutableIntStateOf(1) }
    var active by remember { mutableStateOf<String?>(null) }
    fun at(y: Float) {
        val l = letters[((y / height) * letters.size).toInt().coerceIn(0, letters.lastIndex)]
        if (l != active) {
            active = l; onActive(l); onPick(l)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    fun end() { active = null; onActive(null) }
    val activeIdx = letters.indexOf(active)
    Column(
        modifier.width(if (curve) 54.dp else 26.dp).onSizeChanged { height = it.height.coerceAtLeast(1) }
            .pointerInput(letters) {
                detectVerticalDragGestures(onDragStart = { at(it.y) }, onDragEnd = ::end, onDragCancel = ::end) { c, _ -> c.consume(); at(c.position.y) }
            }
            .pointerInput(letters) { detectTapGestures(onPress = { at(it.y); tryAwaitRelease(); end() }) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        letters.forEachIndexed { i, it ->
            // Em curva: as letras formam um arco e as perto do dedo crescem e se afastam (efeito lupa).
            val t = if (letters.size > 1) i / (letters.size - 1f) else 0.5f
            val bow = if (curve) (kotlin.math.sin(t * Math.PI) * 22).toFloat() else 0f
            val near = if (curve && activeIdx >= 0) (1f - kotlin.math.abs(i - activeIdx) / 3f).coerceAtLeast(0f) else 0f
            Text(
                it, fontSize = (11 + 7 * near).sp, fontWeight = if (it == active) FontWeight.Bold else FontWeight.Medium,
                color = if (it == active) C.accentText else C.muted,
                modifier = Modifier.padding(vertical = 1.5.dp).offset(x = (-bow - 16 * near).dp)
            )
        }
    }
}

// ---------- 2. Essential Grid ----------

@Composable
fun EssentialGrid(
    apps: List<AppEntry>, look: DrawerLook, stats: Map<String, LaunchStat>,
    drawer: DrawerDrag, onApp: (AppEntry) -> Unit, modifier: Modifier = Modifier,
) {
    val cats = remember(apps) { AppCategory.ORDER.filter { c -> apps.any { it.category == c } } }
    var tab by remember { mutableStateOf<String?>(null) }
    val shown = remember(apps, tab, look.tabs) { if (look.tabs && tab != null) apps.filter { it.category == tab } else apps }
    // Na grade, separar por letra deixa buracos: só "nenhum" ou "categoria".
    val secs = remember(shown, look, stats, tab) { sections(shown, if (tab != null || look.group == "letra") look.copy(group = "nenhum") else look, stats) }
    Column(modifier.fillMaxWidth()) {
    if (look.tabs) CategoryTabs(cats, tab) { tab = it }
    LazyVerticalGrid(
        columns = GridCells.Fixed(look.columns),
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy((16 * look.gap).dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        var n = 0
        secs.forEach { (h, list) ->
            if (h.isNotEmpty()) item(key = "h|$h", span = { GridItemSpan(maxLineSpan) }) { SectionHeader(h, Modifier.animateItem()) }
            list.forEach { app ->
                val idx = n++
                item(key = "$h|${app.key}") {
                    Box(Modifier.animateItem()) { Cascade(idx / look.columns, drawer) { GridCell(app, look, look.icon(42, 54, 64)) { onApp(app) } } }
                }
            }
        }
    }
    }
}

/** Abas de categoria (Tudo · Social · Entretenimento…), com a escolhida sublinhada. */
@Composable
private fun CategoryTabs(cats: List<String>, selected: String?, onPick: (String?) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val all = listOf<String?>(null) + cats
        items(all, key = { it ?: "Tudo" }) { c ->
            val sel = c == selected
            Column(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { onPick(c) }.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(c ?: "Tudo", color = if (sel) C.accentText else C.muted, fontSize = 14.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                Box(Modifier.padding(top = 4.dp).width(if (sel) 22.dp else 0.dp).height(2.5.dp).clip(RoundedCornerShape(2.dp)).background(Amber))
            }
        }
    }
}

// ---------- 4. Blocos grandes ----------

@Composable
fun BigBlocks(
    apps: List<AppEntry>, look: DrawerLook, stats: Map<String, LaunchStat>,
    drawer: DrawerDrag, onApp: (AppEntry) -> Unit, modifier: Modifier = Modifier,
) {
    val secs = remember(apps, look, stats) { sections(apps, if (look.group == "letra") look.copy(group = "nenhum") else look, stats) }
    val gap = (10 * look.gap).dp
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(gap), horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        var n = 0
        secs.forEach { (h, list) ->
            if (h.isNotEmpty()) item(key = "h|$h", span = { GridItemSpan(maxLineSpan) }) { SectionHeader(h, Modifier.animateItem()) }
            list.forEach { app ->
                val idx = n++
                item(key = "$h|${app.key}") {
                    Box(Modifier.animateItem()) { Cascade(idx / 2, drawer) { Block(app, look) { onApp(app) } } }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Block(app: AppEntry, look: DrawerLook, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val base = remember(app.key) { tileColor(app) }
    Box {
        Column(
            Modifier.fillMaxWidth().aspectRatio(1.05f).clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(base, lerp(base, Color.White, 0.28f))))
                .combinedClickable(onClick = onClick, onLongClick = { menu = true }).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Image(app.icon, null, Modifier.size(look.icon(52, 64, 78)))
            Text(
                app.label, color = Color.White, fontSize = listOf(14, 16, 18)[look.iconSize].sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp)
            )
        }
        AppMenu(app, menu) { menu = false }
    }
}

private val tileColors = HashMap<String, Color>()

/** Cor de fundo do bloco: a cor média do ícone, escurecida um pouco para o nome branco aparecer bem. */
private fun tileColor(app: AppEntry): Color = tileColors.getOrPut(app.key) {
    runCatching {
        val b = app.icon.asAndroidBitmap()
        var r = 0L; var g = 0L; var bl = 0L; var c = 0
        val step = (minOf(b.width, b.height) / 12).coerceAtLeast(1)
        for (x in 0 until b.width step step) for (y in 0 until b.height step step) {
            val p = b.getPixel(x, y)
            val a = p ushr 24; val pr = (p shr 16) and 255; val pg = (p shr 8) and 255; val pb = p and 255
            val max = maxOf(pr, pg, pb); val min = minOf(pr, pg, pb)
            if (a < 200 || (max - min) < 28) continue // ignora transparente e cinza/branco
            r += pr; g += pg; bl += pb; c++
        }
        if (c == 0) Color(0xFF5B6472)
        else lerp(Color((r / c).toInt(), (g / c).toInt(), (bl / c).toInt()), Color.Black, 0.22f)
    }.getOrDefault(Color(0xFF5B6472))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCell(app: AppEntry, look: DrawerLook, iconSize: Dp, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .combinedClickable(onClick = onClick, onLongClick = { menu = true }).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(app.icon, app.label, Modifier.size(iconSize))
            if (look.showNames) Text(
                app.label, color = C.text, fontSize = if (look.columns >= 5) 10.sp else 11.5.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 5.dp, start = 2.dp, end = 2.dp)
            )
        }
        AppMenu(app, menu) { menu = false }
    }
}

// ---------- 3. Essential Flow ----------

@Composable
fun EssentialFlow(
    apps: List<AppEntry>, look: DrawerLook, stats: Map<String, LaunchStat>,
    drawer: DrawerDrag, onApp: (AppEntry) -> Unit, modifier: Modifier = Modifier,
) {
    val recent = remember(apps, stats) {
        apps.filter { stats[it.key] != null }.sortedByDescending { stats[it.key]!!.last }.take(10)
    }
    val cats = remember(apps, look, stats) {
        val by = sorted(apps, look, stats).groupBy { it.category }
        AppCategory.ORDER.mapNotNull { c -> by[c]?.takeIf { it.isNotEmpty() }?.let { c to it } }
    }
    val icon = look.icon(42, 50, 58)
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy((14 * look.gap).dp),
    ) {
        if (recent.isNotEmpty()) item(key = "recentes") {
            Cascade(0, drawer) {
                Column(Modifier.animateItem()) {
                    Text("Recentes", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp, bottom = 10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                        items(recent, key = { it.key }) { app ->
                            Box(Modifier.width(icon + 22.dp).animateItem()) { GridCell(app, look, icon) { onApp(app) } }
                        }
                    }
                }
            }
        }
        cats.forEachIndexed { i, (name, list) ->
            item(key = "cat|$name") {
                Box(Modifier.animateItem()) { Cascade(i + 1, drawer) { CategoryCard(name, list, look, icon, onApp) } }
            }
        }
    }
}

@Composable
private fun CategoryCard(name: String, apps: List<AppEntry>, look: DrawerLook, icon: Dp, onApp: (AppEntry) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val perRow = 4
    val shown = if (open || apps.size <= perRow * 2) apps else apps.take(perRow * 2)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(C.text.copy(alpha = if (C.dark) 0.08f else 0.06f))
            .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 500f))
            .padding(horizontal = 10.dp, vertical = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("${apps.size}", color = C.muted, fontSize = 13.sp)
        }
        shown.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = (3 * look.gap).dp)) {
                row.forEach { app -> Box(Modifier.weight(1f)) { GridCell(app, look, icon) { onApp(app) } } }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (apps.size > perRow * 2) {
            Text(
                if (open) "Mostrar menos" else "Ver todos (${apps.size})", color = C.accentText, fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(12.dp))
                    .clickable { open = !open }.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}


/** "Social · aberto há 2 h" (estilo Detalhada). */
private fun detail(app: AppEntry, st: LaunchStat?): String {
    val ago = st?.let {
        val m = (System.currentTimeMillis() - it.last) / 60_000
        when {
            m < 1 -> "aberto agora"
            m < 60 -> "aberto há $m min"
            m < 24 * 60 -> "aberto há ${m / 60} h"
            m < 48 * 60 -> "aberto ontem"
            else -> "aberto há ${m / (24 * 60)} dias"
        }
    } ?: "ainda não aberto pela Lume"
    return "${app.category} · $ago"
}

// ---------- Menu Iniciar ----------

@Composable
fun StartMenu(
    apps: List<AppEntry>, look: DrawerLook, stats: Map<String, LaunchStat>, favorites: List<String>,
    drawer: DrawerDrag, onApp: (AppEntry) -> Unit, modifier: Modifier = Modifier,
) {
    // Fixados: os favoritos da tela inicial; se não tiver, os mais abertos.
    val pinned = remember(apps, favorites, stats) {
        val fav = favorites.mapNotNull { k -> apps.firstOrNull { it.key == k } }
        (fav + apps.filter { stats[it.key] != null && it !in fav }.sortedByDescending { stats[it.key]!!.count })
            .ifEmpty { apps }.take(8)
    }
    val all = remember(apps, look, stats) { sorted(apps, look, stats) }
    var asList by remember { mutableStateOf(false) }
    val cols = 4
    LazyVerticalGrid(
        columns = GridCells.Fixed(cols), modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy((10 * look.gap).dp),
    ) {
        item(key = "pinned", span = { GridItemSpan(maxLineSpan) }) {
            Cascade(0, drawer) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(C.card.copy(alpha = if (C.dark) 0.7f else 0.9f)).padding(12.dp)
                ) {
                    Text("Fixados", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
                    pinned.chunked(cols).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            row.forEach { app -> Box(Modifier.weight(1f)) { GridCell(app, look, look.icon(38, 46, 54)) { onApp(app) } } }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        item(key = "allbar", span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Todos os apps", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Row(Modifier.clip(RoundedCornerShape(10.dp)).background(C.text.copy(alpha = 0.08f)).padding(2.dp)) {
                    listOf(false to "Grade", true to "Lista").forEach { (v, t) ->
                        Text(
                            t, color = if (asList == v) Color(0xFF1A1300) else C.text, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (asList == v) Amber else Color.Transparent)
                                .clickable { asList = v }.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
        all.forEachIndexed { i, app ->
            if (asList) item(key = "l|${app.key}", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.animateItem()) { Cascade(i + 2, drawer) { ListRow(app, look) { onApp(app) } } }
            } else item(key = "g|${app.key}") {
                Box(Modifier.animateItem()) { Cascade(i / cols + 2, drawer) { GridCell(app, look, look.icon(42, 50, 58)) { onApp(app) } } }
            }
        }
    }
}

// ---------- Categorias ----------

@Composable
fun CategoryList(
    apps: List<AppEntry>, look: DrawerLook, stats: Map<String, LaunchStat>,
    drawer: DrawerDrag, onApp: (AppEntry) -> Unit, modifier: Modifier = Modifier,
) {
    val cats = remember(apps, look, stats) {
        val by = sorted(apps, look, stats).groupBy { it.category }
        AppCategory.ORDER.mapNotNull { c -> by[c]?.takeIf { it.isNotEmpty() }?.let { c to it } }
    }
    var open by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy((10 * look.gap).dp),
    ) {
        cats.forEachIndexed { i, (name, list) ->
            item(key = "c|$name") {
                Box(Modifier.animateItem()) {
                    Cascade(i, drawer) {
                        val isOpen = open == name
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                                .background(C.card.copy(alpha = if (C.dark) 0.78f else 0.94f))
                                .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 500f))
                        ) {
                            Row(
                                Modifier.fillMaxWidth().clickable { open = if (isOpen) null else name }.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Mini-ícones da categoria (2x2), como uma capa.
                                Column(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(C.text.copy(alpha = 0.07f)).padding(5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    list.take(4).chunked(2).forEach { r ->
                                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            r.forEach { Image(it.icon, null, Modifier.weight(1f).fillMaxSize()) }
                                            if (r.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Text(name, color = C.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${list.size} app${if (list.size == 1) "" else "s"}", color = C.muted, fontSize = 13.sp)
                                }
                                Text(if (isOpen) "⌃" else "›", color = C.muted, fontSize = 22.sp)
                            }
                            if (isOpen) list.chunked(4).forEach { row ->
                                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                                    row.forEach { app -> Box(Modifier.weight(1f)) { GridCell(app, look, look.icon(42, 50, 58)) { onApp(app) } } }
                                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                            if (isOpen) Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
        }
    }
}
