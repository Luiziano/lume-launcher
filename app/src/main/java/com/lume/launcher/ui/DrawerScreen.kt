package com.lume.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import com.lume.launcher.data.AppCategory
import com.lume.launcher.data.AppEntry
import com.lume.launcher.data.Apps
import com.lume.launcher.data.DrawerStyle
import androidx.compose.runtime.CompositionLocalProvider
import java.text.Normalizer

internal fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

@Composable
fun DrawerScreen(vm: LumeViewModel, drawer: DrawerDrag) {
    val ctx = LocalContext.current
    val focusManager = LocalFocusManager.current
    var q by remember { mutableStateOf("") }
    var openFolder by remember { mutableStateOf<String?>(null) }
    // Última pasta aberta (para a animação de fechar) e de onde ela saiu na tela.
    var lastFolder by remember { mutableStateOf<String?>(null) }
    val tileCenters = remember { mutableMapOf<String, Offset>() }
    var rootSize by remember { mutableStateOf(IntSize(1, 1)) }
    val results = remember(q, vm.apps) {
        val nq = norm(q.trim())
        if (nq.isEmpty()) emptyList() else vm.apps.filter { norm(it.label).contains(nq) }
    }
    val folders = remember(vm.apps) {
        val byCat = vm.apps.groupBy { it.category }
        AppCategory.ORDER.mapNotNull { c -> byCat[c]?.takeIf { it.isNotEmpty() }?.let { c to it } }
    }
    fun launch(app: AppEntry) { Apps.launch(ctx, app); vm.recordLaunch(app); vm.screen = Screen.Home }
    fun askLume() { vm.newChat(); vm.send(q); vm.screen = Screen.Chat }

    BackHandler(enabled = openFolder != null) { openFolder = null }

    // A gaveta continua montada depois de fechar: limpa a busca e a pasta para a próxima vez.
    LaunchedEffect(vm.screen) {
        if (vm.screen != Screen.Drawer) { q = ""; openFolder = null; focusManager.clearFocus() }
    }

    // Puxar a lista para baixo quando ela já está no topo fecha a gaveta, acompanhando o dedo.
    val closeOnPull = remember(drawer) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Gaveta meio fechada e o dedo subindo de novo: reabre antes de rolar a lista.
                if (source == NestedScrollSource.UserInput && drawer.progress < 1f && available.y < 0f) {
                    drawer.drag(available.y); return available
                }
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    drawer.drag(available.y); return available
                }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drawer.progress < 1f) { drawer.release(available.y); return available }
                return Velocity.Zero
            }
        }
    }

    val look = vm.drawerLook
    val systemDark = C.dark
    val dark = when (look.theme) { "claro" -> false; "escuro" -> true; else -> systemDark }
    CompositionLocalProvider(LocalLume provides lumePalette(dark)) {
    val bg = if (C.dark) Color(0xFF0A0C19).copy(alpha = 0.72f) else Color(0xFFF2F2F7).copy(alpha = 0.82f)
    Box(
        Modifier.fillMaxSize().background(bg).onGloballyPositioned { rootSize = it.size }
            .nestedScroll(closeOnPull)
            // Arrastar na parte de cima (busca) também fecha.
            .draggable(
                state = rememberDraggableState { drawer.drag(it) },
                orientation = Orientation.Vertical,
                enabled = openFolder == null,
                onDragStopped = { v -> drawer.release(v) }
            )
    ) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            TextField(
                value = q, onValueChange = { q = it },
                placeholder = { Text("Buscar apps ou perguntar à Lume") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    when {
                        results.isNotEmpty() -> launch(results.first())
                        q.isNotBlank() -> askLume()
                    }
                }),
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedTextColor = C.text, unfocusedTextColor = C.text,
                    focusedPlaceholderColor = C.muted, unfocusedPlaceholderColor = C.muted,
                    focusedLeadingIconColor = C.muted, unfocusedLeadingIconColor = C.muted,
                    cursorColor = Amber,
                    focusedContainerColor = C.text.copy(alpha = 0.1f),
                    unfocusedContainerColor = C.text.copy(alpha = 0.1f),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 4.dp)
            )

            if (q.isNotBlank()) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().clickable { askLume() }.padding(horizontal = 24.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(12.dp).background(Amber, RoundedCornerShape(6.dp)))
                            Spacer(Modifier.width(18.dp))
                            Text("Perguntar à Lume: “$q”", color = C.accentText, fontSize = 16.sp)
                        }
                    }
                    items(results, key = { it.key }) { app -> Box(Modifier.animateItem()) { AppRow(app) { launch(app) } } }
                }
            } else when (look.style) {
                DrawerStyle.LIST -> EssentialList(vm.apps, look, vm.launchStats, drawer, ::launch, Modifier.weight(1f))
                DrawerStyle.CARDS -> EssentialList(vm.apps, look, vm.launchStats, drawer, ::launch, Modifier.weight(1f), variant = "cards", usage = vm.usage?.todayByPkg ?: emptyMap())
                DrawerStyle.DETAILED -> EssentialList(vm.apps, look, vm.launchStats, drawer, ::launch, Modifier.weight(1f), variant = "detailed")
                DrawerStyle.START -> StartMenu(vm.apps, look, vm.launchStats, vm.favorites, drawer, ::launch, Modifier.weight(1f))
                DrawerStyle.CATEGORIES -> CategoryList(vm.apps, look, vm.launchStats, drawer, ::launch, Modifier.weight(1f))
                DrawerStyle.GRID -> EssentialGrid(vm.apps, look, vm.launchStats, drawer, ::launch, Modifier.weight(1f))
                DrawerStyle.FLOW -> EssentialFlow(vm.apps, look, vm.launchStats, drawer, ::launch, Modifier.weight(1f))
                DrawerStyle.BLOCKS -> BigBlocks(vm.apps, look, vm.launchStats, drawer, ::launch, Modifier.weight(1f))
                DrawerStyle.FOLDERS -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    itemsIndexed(folders, key = { _, f -> f.first }) { i, (name, apps) ->
                        // Pastas surgem em cascata conforme a gaveta sobe (seguindo o dedo).
                        Cascade(i, drawer) {
                            FolderTile(
                                name, apps, onApp = ::launch,
                                onOpen = { focusManager.clearFocus(); lastFolder = name; openFolder = name },
                                modifier = Modifier.onGloballyPositioned { c ->
                                    tileCenters[name] = c.boundsInRoot().center
                                }
                            )
                        }
                    }
                }
            }
        }

        // Pasta aberta: todos os apps daquela categoria.
        val current = folders.firstOrNull { it.first == (openFolder ?: lastFolder) }
        val origin = tileCenters[openFolder ?: lastFolder]?.let {
            TransformOrigin((it.x / rootSize.width).coerceIn(0f, 1f), (it.y / rootSize.height).coerceIn(0f, 1f))
        } ?: TransformOrigin.Center
        AnimatedVisibility(visible = openFolder != null, enter = fadeIn(tween(220)), exit = fadeOut(tween(260))) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { openFolder = null }
            )
        }
        // A pasta cresce a partir do lugar onde ela estava, como no iPhone.
        AnimatedVisibility(
            visible = openFolder != null && current != null,
            enter = scaleIn(spring(dampingRatio = 0.82f, stiffness = 650f), initialScale = 0.15f, transformOrigin = origin) + fadeIn(tween(160)),
            exit = scaleOut(tween(200), targetScale = 0.15f, transformOrigin = origin) + fadeOut(tween(220)),
        ) {
            val (name, apps) = current ?: return@AnimatedVisibility
            Box(
                Modifier.fillMaxSize()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { openFolder = null }
                    .systemBarsPadding(),
                contentAlignment = Alignment.Center
            ) {
                Column(Modifier.padding(horizontal = 22.dp)) {
                    Text(name, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 6.dp, bottom = 14.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)
                            .clip(RoundedCornerShape(30.dp))
                            .background(if (C.dark) Color(0xFF2C2C2E) else Color(0xFFF7F7F9))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        itemsIndexed(apps, key = { _, a -> a.key }) { i, app -> Pop(i) { AppIconWithLabel(app) { launch(app) } } }
                    }
                }
            }
        }
    }
    }
}

/**
 * Sobe e aparece em cascata conforme a gaveta abre: cada pasta começa um pouco depois da anterior.
 * Lê o progresso só na fase de desenho, então não recompõe nada durante a animação.
 */
@Composable
internal fun Cascade(index: Int, drawer: DrawerDrag, content: @Composable () -> Unit) {
    val start = index.coerceAtMost(8) * 0.045f
    Box(Modifier.graphicsLayer {
        val t = ((drawer.progress - start) / (1f - start)).coerceIn(0f, 1f)
        val e = 1f - (1f - t) * (1f - t) // desacelera no fim
        alpha = e
        translationY = (1f - e) * 90f
        val sc = 0.9f + 0.1f * e
        scaleX = sc; scaleY = sc
    }) { content() }
}

/** Ícone "pulando" para dentro da pasta aberta. */
@Composable
private fun Pop(index: Int, content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(40L + index.coerceAtMost(16) * 16L)
        a.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 700f))
    }
    Box(Modifier.graphicsLayer {
        alpha = a.value.coerceIn(0f, 1f)
        val sc = 0.5f + 0.5f * a.value
        scaleX = sc; scaleY = sc
    }) { content() }
}

/** Pasta como na Biblioteca de Apps: 3 apps grandes + um quadradinho com os demais. */
@Composable
private fun FolderTile(name: String, apps: List<AppEntry>, onApp: (AppEntry) -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Column(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(26.dp))
                .background(C.text.copy(alpha = if (C.dark) 0.10f else 0.07f))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val big = if (apps.size <= 4) apps else apps.take(3)
            for (row in 0 until 2) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (col in 0 until 2) {
                        val i = row * 2 + col
                        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                            when {
                                i < big.size -> AppIcon(big[i], Modifier.fillMaxSize()) { onApp(big[i]) }
                                i == 3 && apps.size > 4 -> MiniCluster(apps.drop(3).take(4), onOpen)
                            }
                        }
                    }
                }
            }
        }
        Text(
            name, color = C.text, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(top = 6.dp)
        )
    }
}

@Composable
private fun MiniCluster(apps: List<AppEntry>, onOpen: () -> Unit) {
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpen).padding(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        for (row in 0 until 2) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (col in 0 until 2) {
                val a = apps.getOrNull(row * 2 + col)
                Box(Modifier.weight(1f).fillMaxSize()) {
                    if (a != null) Image(a.icon, null, Modifier.fillMaxSize())
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppIcon(app: AppEntry, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Image(
            app.icon, app.label,
            Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
        )
        AppMenu(app, menu) { menu = false }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppIconWithLabel(app: AppEntry, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = { menu = true }),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(app.icon, null, Modifier.size(54.dp))
            Text(
                app.label, color = C.text, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp)
            )
        }
        AppMenu(app, menu) { menu = false }
    }
}

@Composable
internal fun AppMenu(app: AppEntry, expanded: Boolean, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        val vm = androidx.lifecycle.viewmodel.compose.viewModel<LumeViewModel>()
        DropdownMenuItem(text = { Text(if (vm.isFavorite(app)) "Tirar dos favoritos" else "⭐ Favoritar") }, onClick = { vm.toggleFavorite(app); onDismiss() })
        DropdownMenuItem(text = { Text("Informações do app") }, onClick = { Apps.openInfo(ctx, app.pkg); onDismiss() })
        DropdownMenuItem(text = { Text("Desinstalar") }, onClick = { Apps.uninstall(ctx, app.pkg); onDismiss() })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(app: AppEntry, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(horizontal = 24.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(app.icon, null, Modifier.size(38.dp))
            Spacer(Modifier.width(18.dp))
            Text(app.label, fontSize = 18.sp, color = C.text)
        }
        AppMenu(app, menu) { menu = false }
    }
}
