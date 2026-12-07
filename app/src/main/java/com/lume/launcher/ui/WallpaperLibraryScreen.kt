package com.lume.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import com.lume.launcher.LumeViewModel
import com.lume.launcher.agent.WallpaperLibrary
import com.lume.launcher.agent.Wallpapers
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val ALL = "Todos"
private const val COLORS = "Cores da Lume"

/** Um papel de parede da biblioteca (imagem online) ou um degradê que já vem no app. */
private sealed interface Wall {
    val key: String
    val title: String
    data class Online(val item: WallpaperLibrary.Item) : Wall { override val key = item.id; override val title = item.title }
    data class BuiltIn(val theme: Wallpapers.Theme) : Wall { override val key = "lume_" + theme.id; override val title = theme.name }
}

@Composable
fun WallpaperLibraryScreen(vm: LumeViewModel) {
    LaunchedEffect(Unit) { if (vm.library == null) vm.loadLibrary() }
    var category by rememberSaveable { mutableStateOf(ALL) }
    var preview by remember { mutableStateOf<Wall?>(null) }
    val lib = vm.library
    val categories = listOf(ALL) + (lib?.categories ?: emptyList()) + COLORS
    val walls: List<Wall> = when (category) {
        COLORS -> Wallpapers.all.map { Wall.BuiltIn(it) }
        ALL -> lib?.items.orEmpty().map { Wall.Online(it) } + Wallpapers.all.map { Wall.BuiltIn(it) }
        else -> lib?.items.orEmpty().filter { it.category == category }.map { Wall.Online(it) }
    }

    Column(Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            items(categories) { c ->
                val on = c == category
                Text(
                    c, color = if (on) Color(0xFF1A1300) else C.text, fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Amber else C.card)
                        .clickable { category = c }.padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (lib == null && category != COLORS) item(span = { GridItemSpan(3) }) {
                Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val err = vm.libraryError
                    if (err == null) { CircularProgressIndicator(color = Amber); Text("Carregando a biblioteca…", color = C.muted, modifier = Modifier.padding(top = 10.dp)) }
                    else { Text(err, color = C.muted); TextButton(onClick = vm::loadLibrary) { Text("Tentar de novo") } }
                }
            }
            itemsIndexed(walls, key = { _, w -> category + w.key }) { i, w ->
                Tile(i, w) { preview = w }
            }
        }
    }

    preview?.let { w -> Preview(vm, w) { preview = null } }
}

@Composable
private fun Tile(index: Int, w: Wall, onClick: () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index.coerceAtMost(12) * 35L)
        a.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow))
    }
    Column(Modifier.graphicsLayer { alpha = a.value.coerceIn(0f, 1f); translationY = (1f - a.value) * 60f }) {
        Box(Modifier.fillMaxWidth().aspectRatio(9f / 19.5f).clip(RoundedCornerShape(16.dp)).background(C.card).clickable(onClick = onClick)) {
            WallImage(w, thumb = true)
        }
        Text(
            w.title, color = C.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 5.dp)
        )
    }
}

@Composable
private fun WallImage(w: Wall, thumb: Boolean) {
    when (w) {
        is Wall.BuiltIn -> Box(
            Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(w.theme.top), Color(w.theme.bottom))))
        ) {
            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(w.theme.glow).copy(alpha = 0.45f), Color.Transparent))))
        }
        is Wall.Online -> SubcomposeAsyncImage(
            model = WallpaperLibrary.url(if (thumb) w.item.thumb else w.item.image),
            contentDescription = w.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            loading = { Shimmer() },
        )
    }
}

@Composable
private fun Shimmer() {
    val t = rememberInfiniteTransition(label = "shimmer")
    val a by t.animateFloat(0.04f, 0.14f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a")
    Box(Modifier.fillMaxSize().background(C.text.copy(alpha = a)))
}

/** Tela cheia mostrando como fica na tela de bloqueio, com os botões para aplicar. */
@Composable
private fun Preview(vm: LumeViewModel, w: Wall, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val now = remember { LocalDateTime.now() }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            // Thumbnail primeiro (já está no cache), imagem grande por cima quando chegar.
            if (w is Wall.Online) AsyncImage(WallpaperLibrary.url(w.item.thumb), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            WallImage(w, thumb = false)

            AnimatedVisibility(shown, enter = fadeIn(tween(400)) + slideInVertically(tween(500)) { -it / 6 }) {
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        now.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale("pt", "BR"))),
                        color = Color.White.copy(alpha = 0.9f), fontSize = 16.sp
                    )
                    Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Color.White, fontSize = 84.sp, fontWeight = FontWeight.Light)
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.statusBarsPadding().padding(8.dp).align(Alignment.TopEnd)) {
                Icon(Icons.Default.Close, "Fechar", tint = Color.White)
            }

            AnimatedVisibility(
                shown, modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn()
            ) {
                Column(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(14.dp)
                        .clip(RoundedCornerShape(28.dp)).background(Color(0xCC111318)).padding(18.dp)
                ) {
                    Text(w.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    val sub = (w as? Wall.Online)?.item?.subtitle.orEmpty()
                    if (sub.isNotBlank()) Text(sub, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    val busy = vm.applyingWallpaper != null
                    if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = Amber, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text("  Aplicando…", color = Color.White)
                    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(Triple("As duas", true, true), Triple("Início", true, false), Triple("Bloqueio", false, true)).forEachIndexed { i, (label, home, lock) ->
                            Text(
                                label, color = if (i == 0) Color(0xFF1A1300) else Color.White, fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                    .background(if (i == 0) Amber else Color.White.copy(alpha = 0.14f))
                                    .clickable {
                                        when (w) {
                                            is Wall.Online -> vm.applyLibraryWallpaper(w.item, home, lock)
                                            is Wall.BuiltIn -> vm.applyWallpaper(w.theme, home, lock)
                                        }
                                        if (w is Wall.BuiltIn) onClose()
                                    }
                                    .padding(vertical = 13.dp)
                            )
                        }
                    }
                }
            }
        }
        // Fecha sozinho quando terminar de aplicar.
        var wasBusy by remember { mutableStateOf(false) }
        LaunchedEffect(vm.applyingWallpaper) {
            if (vm.applyingWallpaper != null) wasBusy = true else if (wasBusy) onClose()
        }
    }
}
