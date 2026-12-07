package com.lume.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import com.lume.launcher.data.Chat
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val suggestions = listOf(
    "Me ajude a organizar o meu dia",
    "Lembre que eu acordo às 7h",
    "Ideias rápidas para o jantar",
    "Como posso ser mais produtivo hoje?",
)

@Composable
fun ChatScreen(vm: LumeViewModel, onVoice: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var showChats by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Chat?>(null) }
    val listState = rememberLazyListState()
    val total = vm.messages.size + if (vm.thinking) 1 else 0
    LaunchedEffect(total, vm.streamingText?.length?.div(80)) { if (total > 0) listState.animateScrollToItem(total - 1) }
    // Só as mensagens que chegam depois de abrir o chat entram animadas.
    val openedAt = remember(vm.chatId == null) { System.currentTimeMillis() - 1500 }
    val current = vm.chats.firstOrNull { it.id == vm.chatId }

    fun submit() { if (input.isNotBlank() && !vm.thinking) { vm.send(input); input = "" } }

    BackHandler(enabled = showChats) { showChats = false }

    Box(Modifier.fillMaxSize().background(C.screen)) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.screen = Screen.Home }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                IconButton(onClick = { showChats = true }) { Icon(Icons.Default.Menu, "Seus chats", tint = C.text.copy(alpha = 0.8f)) }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        current?.title ?: "Novo chat", fontSize = 18.sp, color = C.text, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text("Lume", fontSize = 12.sp, color = C.muted)
                }
                if (current != null) {
                    IconButton(onClick = { vm.newChat() }) { Icon(Icons.Default.Add, "Novo chat", tint = Amber) }
                    IconButton(onClick = { toDelete = current }) {
                        Icon(Icons.Default.Delete, "Apagar este chat", tint = C.text.copy(alpha = 0.6f))
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (vm.messages.isEmpty() && !vm.thinking) item(key = "empty") {
                    EmptyChat(vm, onSuggestion = { vm.send(it) }, onOpen = { vm.openChat(it.id) }, onAll = { showChats = true })
                }
                items(vm.messages, key = { "${it.id}-${it.createdAt}" }) { m ->
                    Bubble(m.role == "user", m.text, fresh = m.createdAt > openedAt, modifier = Modifier.animateItem())
                }
                if (vm.thinking) item(key = "thinking") {
                    val partial = vm.streamingText
                    if (!partial.isNullOrBlank()) Bubble(false, partial)
                    else {
                        var secs by remember { mutableStateOf(0) }
                        LaunchedEffect(vm.thinkingSince) {
                            while (true) { secs = ((System.currentTimeMillis() - vm.thinkingSince) / 1000).toInt(); delay(500) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TypingDots()
                            if (secs >= 2) Text("  ${secs}s", color = C.muted, fontSize = 13.sp)
                            TextButton(onClick = vm::cancelAnswer) { Text("Cancelar") }
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = input, onValueChange = { input = it },
                    placeholder = { Text(if (current == null) "Sobre o que vamos falar?" else "Mensagem para a Lume") },
                    maxLines = 5,
                    shape = RoundedCornerShape(24.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = C.text.copy(alpha = 0.1f),
                        unfocusedContainerColor = C.text.copy(alpha = 0.1f),
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.weight(1f)
                )
                if (input.isBlank()) IconButton(onClick = onVoice) { Icon(MicIcon, "Falar", tint = C.text) }
                else IconButton(onClick = ::submit, enabled = !vm.thinking) { Icon(Icons.AutoMirrored.Filled.Send, "Enviar", tint = Amber) }
            }
        }

        // Painel com todos os chats, deslizando da esquerda.
        AnimatedVisibility(visible = showChats, enter = fadeIn(tween(220)), exit = fadeOut(tween(220))) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showChats = false }
            )
        }
        AnimatedVisibility(
            visible = showChats,
            enter = slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { -it } + fadeIn(),
            exit = slideOutHorizontally(tween(220)) { -it } + fadeOut(tween(220)),
        ) {
            ChatsPanel(
                vm,
                onNew = { vm.newChat(); showChats = false },
                onOpen = { vm.openChat(it.id); showChats = false },
                onDelete = { toDelete = it },
            )
        }
    }

    toDelete?.let { chat ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Apagar este chat?") },
            text = { Text("“${chat.title}” e todas as mensagens dele serão apagados. O que a Lume aprendeu sobre você continua salvo.") },
            confirmButton = { TextButton(onClick = { vm.deleteChat(chat.id); toDelete = null }) { Text("Apagar") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun EmptyChat(vm: LumeViewModel, onSuggestion: (String) -> Unit, onOpen: (Chat) -> Unit, onAll: () -> Unit) {
    Column(Modifier.padding(top = 28.dp, start = 8.dp, end = 8.dp)) {
        AppearIn(0) {
            Text("Oi${vm.firstName?.let { ", $it" } ?: ""}! Sobre o que vamos falar?", fontSize = 22.sp, color = C.text)
        }
        AppearIn(1) {
            Text(
                "Cada assunto vira um chat separado. Você pode voltar nele depois ou apagar quando quiser.",
                fontSize = 13.sp, color = C.muted, modifier = Modifier.padding(top = 6.dp)
            )
        }
        if (!vm.aiReady) {
            Spacer(Modifier.height(12.dp))
            Text("A IA ainda não está ativada nesta versão. Verifique se há atualização.", color = C.accentText)
        }
        Spacer(Modifier.height(18.dp))
        suggestions.forEachIndexed { i, s ->
            AppearIn(2 + i) {
                Text(
                    s, color = C.text.copy(alpha = 0.85f),
                    modifier = Modifier.padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                        .background(C.text.copy(alpha = 0.08f)).clickable { onSuggestion(s) }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
        if (vm.chats.isNotEmpty()) {
            AppearIn(6) {
                Row(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Seus chats", color = C.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (vm.chats.size > 4) Text("Ver todos", color = C.accentText, fontSize = 14.sp, modifier = Modifier.clickable(onClick = onAll))
                }
            }
            vm.chats.take(4).forEachIndexed { i, c ->
                AppearIn(7 + i) { ChatRow(c, onClick = { onOpen(c) }) }
            }
        }
    }
}

@Composable
private fun ChatsPanel(vm: LumeViewModel, onNew: () -> Unit, onOpen: (Chat) -> Unit, onDelete: (Chat) -> Unit) {
    Column(
        Modifier.fillMaxHeight().width(310.dp)
            .clip(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp))
            .background(if (C.dark) Color(0xFF15171F) else Color(0xFFF7F7F9))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            .systemBarsPadding()
            .padding(horizontal = 12.dp)
    ) {
        Text("Seus chats", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Amber.copy(alpha = 0.16f))
                .clickable(onClick = onNew).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Add, null, tint = Amber)
            Text("  Novo chat", color = C.text, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        if (vm.chats.isEmpty()) Text(
            "Nenhum chat ainda. Mande uma mensagem e ela vira o seu primeiro chat.",
            color = C.muted, fontSize = 14.sp, modifier = Modifier.padding(12.dp)
        )
        LazyColumn(Modifier.weight(1f)) {
            items(vm.chats, key = { it.id }) { c ->
                Row(
                    Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(if (c.id == vm.chatId) C.text.copy(alpha = 0.08f) else Color.Transparent)
                        .clickable { onOpen(c) }.padding(start = 14.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(c.title, color = C.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(whenText(c.updatedAt), color = C.muted, fontSize = 12.sp)
                    }
                    IconButton(onClick = { onDelete(c) }) { Icon(Icons.Default.Delete, "Apagar chat", tint = C.text.copy(alpha = 0.45f)) }
                }
            }
        }
    }
}

@Composable
private fun ChatRow(c: Chat, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(16.dp))
            .background(C.text.copy(alpha = 0.05f)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Amber.copy(alpha = 0.8f)))
        Text("  ${c.title}", color = C.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(whenText(c.updatedAt), color = C.muted, fontSize = 12.sp)
    }
}

private fun whenText(ms: Long): String {
    val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val today = LocalDate.now()
    return when (t.toLocalDate()) {
        today -> t.format(DateTimeFormatter.ofPattern("HH:mm"))
        today.minusDays(1) -> "ontem"
        else -> t.format(DateTimeFormatter.ofPattern("dd/MM"))
    }
}

/** Entra subindo e aparecendo, um pouquinho depois do anterior (efeito cascata). */
@Composable
fun AppearIn(index: Int, content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index.coerceAtMost(12) * 45L)
        a.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
    }
    Box(Modifier.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 36f }) { content() }
}

@Composable
private fun TypingDots() {
    val t = rememberInfiniteTransition(label = "dots")
    Row(
        Modifier.clip(RoundedCornerShape(20.dp)).background(C.card).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        repeat(3) { i ->
            val y by t.animateFloat(
                0f, 1f,
                infiniteRepeatable(tween(520, delayMillis = i * 140, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "dot$i"
            )
            Box(
                Modifier.size(8.dp).graphicsLayer { translationY = -y * 8f; alpha = 0.45f + y * 0.55f }
                    .clip(CircleShape).background(C.text)
            )
        }
    }
}

@Composable
private fun Bubble(mine: Boolean, text: String, dim: Boolean = false, fresh: Boolean = false, modifier: Modifier = Modifier) {
    val a = remember { Animatable(if (fresh) 0f else 1f) }
    LaunchedEffect(Unit) { if (fresh) a.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)) }
    Row(
        modifier.then(if (dim) Modifier else Modifier.fillMaxWidth())
            .graphicsLayer {
                alpha = a.value.coerceIn(0f, 1f)
                val s = 0.85f + 0.15f * a.value
                scaleX = s; scaleY = s
                translationY = (1f - a.value) * 40f
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (mine) 1f else 0f, 1f)
            },
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start
    ) {
        SelectionContainer {
            Text(
                text,
                color = if (mine) Color(0xFF1A1300) else C.text.copy(alpha = if (dim) 0.5f else 0.95f),
                fontSize = 16.sp,
                modifier = Modifier.widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (mine) Amber else C.card)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}
