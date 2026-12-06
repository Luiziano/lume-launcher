package com.lume.launcher.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.lume.launcher.music.MusicState
import com.lume.launcher.music.Track
import java.time.LocalTime

private val Bg = Color(0xFF121212)
private val Surface1 = Color(0xFF1E1E1E)
private val Surface2 = Color(0xFF2A2A2A)
private val TextHi = Color(0xFFFFFFFF)
private val TextLo = Color(0xFFB3B3B3)

private data class Genre(val name: String, val query: String, val color: Color)

private val genres = listOf(
    Genre("Sertanejo", "sertanejo mais tocadas", Color(0xFFE8115B)),
    Genre("Funk", "funk mais tocados", Color(0xFF8D67AB)),
    Genre("Pop", "pop hits", Color(0xFF148A08)),
    Genre("Pagode", "pagode mais tocados", Color(0xFFE1118C)),
    Genre("Rap e Trap", "trap nacional", Color(0xFFBA5D07)),
    Genre("Gospel", "louvores mais tocados", Color(0xFF1E3264)),
    Genre("Rock", "rock classico", Color(0xFFE91429)),
    Genre("Lo-fi para focar", "lofi para estudar", Color(0xFF477D95)),
    Genre("Eletrônica", "musica eletronica", Color(0xFF0D73EC)),
    Genre("MPB", "mpb classicos", Color(0xFF27856A)),
)

@Composable
fun MusicScreen(m: MusicState) {
    val focus = LocalFocusManager.current
    LazyColumn(
        Modifier.fillMaxSize().background(Bg).systemBarsPadding(),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            val h = LocalTime.now().hour
            Text(
                when (h) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" },
                color = TextHi, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 12.dp)
            )
            SearchBar(m) { focus.clearFocus() }
        }

        if (m.current != null) item { NowPlaying(m) }

        when {
            m.searching -> item {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Amber)
                }
            }
            m.searchError != null -> item {
                Text(m.searchError!!, color = TextLo, fontSize = 15.sp, modifier = Modifier.padding(24.dp))
            }
            m.results.isNotEmpty() -> {
                item { SectionTitle("Resultados para “${m.lastSearch}”") }
                items(m.results, key = { "r" + it.id }) { t -> TrackRow(m, t, m.results) }
            }
            else -> {
                if (m.recents.isNotEmpty()) {
                    item { SectionTitle("Tocadas recentemente") }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(m.recents, key = { "rec" + it.id }) { t -> RecentCard(t) { m.play(t, m.recents) } }
                        }
                    }
                }
                if (m.likes.isNotEmpty()) {
                    item { SectionTitle("Suas curtidas") }
                    items(m.likes.take(10), key = { "l" + it.id }) { t -> TrackRow(m, t, m.likes) }
                }
                item { SectionTitle("Navegar por gêneros") }
                items(genres.chunked(2)) { row ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        row.forEach { g ->
                            Box(
                                Modifier.weight(1f).height(92.dp).clip(RoundedCornerShape(10.dp)).background(g.color)
                                    .clickable { focus.clearFocus(); m.search(g.query) }
                                    .padding(12.dp)
                            ) {
                                Text(g.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchBar(m: MusicState, onSearch: () -> Unit) {
    TextField(
        value = m.query, onValueChange = { m.query = it },
        placeholder = { Text("O que você quer ouvir?", color = Color(0xFF535353)) },
        leadingIcon = { Icon(Icons.Default.Search, null, tint = Color(0xFF121212)) },
        trailingIcon = {
            if (m.query.isNotEmpty() || m.results.isNotEmpty()) IconButton(onClick = { m.clearSearch() }) {
                Icon(Icons.Default.Close, "Limpar", tint = Color(0xFF121212))
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch(); m.search() }),
        shape = RoundedCornerShape(8.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
            focusedTextColor = Color(0xFF121212), unfocusedTextColor = Color(0xFF121212),
            cursorColor = Color(0xFF121212),
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, color = TextHi, fontSize = 21.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 26.dp, bottom = 12.dp)
    )
}

@Composable
private fun NowPlaying(m: MusicState) {
    val t = m.current ?: return
    Column(
        Modifier.padding(start = 18.dp, end = 18.dp, top = 20.dp).clip(RoundedCornerShape(14.dp))
            .background(Surface1).padding(14.dp)
    ) {
        // Player oficial do YouTube (precisa ficar visível enquanto toca).
        AndroidView(
            factory = { m.webView() },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))
        )
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.title, color = TextHi, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, color = TextLo, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LikeButton(m, t)
        }
        var dragging by remember { mutableStateOf<Float?>(null) }
        val max = m.duration.coerceAtLeast(1f)
        Slider(
            value = (dragging ?: m.position).coerceIn(0f, max),
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { m.seekTo(it) }; dragging = null },
            valueRange = 0f..max,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0xFF4D4D4D)),
            modifier = Modifier.fillMaxWidth().height(28.dp)
        )
        Row(Modifier.fillMaxWidth()) {
            Text(time(dragging ?: m.position), color = TextLo, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))
            Text(time(m.duration), color = TextLo, fontSize = 11.sp)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { m.previous() }) { Icon(PrevIcon, "Anterior", tint = TextHi, modifier = Modifier.size(34.dp)) }
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(Color.White).clickable { m.toggle() },
                contentAlignment = Alignment.Center
            ) {
                if (m.buffering) CircularProgressIndicator(color = Color.Black, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                else Icon(if (m.playing) PauseIcon else Icons.Default.PlayArrow, if (m.playing) "Pausar" else "Tocar",
                    tint = Color.Black, modifier = Modifier.size(36.dp))
            }
            IconButton(onClick = { m.next() }) { Icon(NextIcon, "Próxima", tint = TextHi, modifier = Modifier.size(34.dp)) }
        }
        val up = m.queue.getOrNull(m.index + 1)
        if (up != null) Text(
            "A seguir: ${up.title}", color = TextLo, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
private fun LikeButton(m: MusicState, t: Track) {
    val liked = m.isLiked(t)
    IconButton(onClick = { m.toggleLike(t) }) {
        Icon(
            if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            if (liked) "Descurtir" else "Curtir",
            tint = if (liked) Amber else TextLo
        )
    }
}

@Composable
private fun TrackRow(m: MusicState, t: Track, list: List<Track>) {
    val isCurrent = m.current?.id == t.id
    Row(
        Modifier.fillMaxWidth().clickable { m.play(t, list) }.padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = t.thumb, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(6.dp)).background(Surface2)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, color = if (isCurrent) Amber else TextHi, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, color = TextLo, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LikeButton(m, t)
    }
}

@Composable
private fun RecentCard(t: Track, onClick: () -> Unit) {
    Column(Modifier.width(140.dp).clickable(onClick = onClick)) {
        AsyncImage(
            model = t.thumb, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(140.dp).clip(RoundedCornerShape(8.dp)).background(Surface2)
        )
        Text(t.title, color = TextHi, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

private fun time(sec: Float): String {
    val s = sec.toInt().coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes(path), fill = SolidColor(Color.White)).build()

private val PauseIcon by lazy { icon("Pause", "M6,19h4V5H6v14zM14,5v14h4V5h-4z") }
private val PrevIcon by lazy { icon("Prev", "M6,6h2v12H6zM9.5,12l8.5,6V6z") }
private val NextIcon by lazy { icon("Next", "M6,18l8.5,-6L6,6v12zM16,6v12h2V6h-2z") }
