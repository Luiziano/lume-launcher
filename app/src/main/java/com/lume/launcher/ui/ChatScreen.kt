package com.lume.launcher.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import com.lume.launcher.data.Chat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Atalhos da tela inicial do chat: o que a Lume sabe fazer, em um toque. */
private data class Suggestion(val emoji: String, val tint: Color, val title: String, val hint: String, val prompt: String)

private val suggestions = listOf(
    Suggestion("📅", Color(0xFF4F8CFF), "Organizar o dia", "Um plano para hoje", "Me ajude a organizar o meu dia"),
    Suggestion("⏰", Color(0xFFFF7A45), "Criar alarme", "Ex.: amanhã às 7h", "Crie um alarme para amanhã às 7h"),
    Suggestion("🖼️", Color(0xFF8E5CF7), "Papel de parede", "Um versículo bonito", "Troque meu papel de parede por um versículo bonito da biblioteca"),
    Suggestion("🍽️", Color(0xFF30B85C), "Ideias de jantar", "Rápidas e fáceis", "Me dê ideias rápidas e fáceis para o jantar"),
    Suggestion("🧠", Color(0xFFFF4D8D), "Lembrar algo", "Ex.: acordo às 7h", "Lembre que eu acordo às 7h"),
    Suggestion("💡", Color(0xFFFFB020), "Ser produtivo", "Dicas para hoje", "Como posso ser mais produtivo hoje?"),
)

private val MaxContent = 720.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(vm: LumeViewModel, onVoice: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var showChats by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Chat?>(null) }
    var toRename by remember { mutableStateOf<Chat?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val total = vm.messages.size + if (vm.thinking) 1 else 0
    LaunchedEffect(total, vm.streamingText?.length?.div(80)) { if (total > 0) listState.animateScrollToItem(total - 1) }
    // Só as mensagens que chegam depois de abrir o chat entram animadas.
    val openedAt = remember(vm.chatId == null) { System.currentTimeMillis() - 1500 }
    val current = vm.chats.firstOrNull { it.id == vm.chatId }
    val scrolled by remember { derivedStateOf { listState.canScrollBackward } }
    val notAtBottom by remember { derivedStateOf { listState.canScrollForward } }

    // Ditado contínuo (estilo Claude): o texto vai sendo escrito, pausas não cortam, você corrige e envia.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val dictation = remember { com.lume.launcher.voice.Dictation(ctx) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        dictation.bias = { vm.voiceBias() }
        dictation.onText = { input = com.lume.launcher.voice.Dictation.append(input, it) }
        onDispose { dictation.destroy() }
    }
    val micPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { ok -> if (ok) dictation.start() else vm.toast = "Sem o microfone não dá para ditar." }
    fun mic() {
        when {
            dictation.active -> dictation.stop()
            !dictation.available -> onVoice()
            ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED -> dictation.start()
            else -> micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }
    LaunchedEffect(dictation.error) { dictation.error?.let { vm.toast = it } }

    fun submit() {
        if (dictation.active) dictation.stop()
        if (input.isNotBlank() && !vm.thinking) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            vm.send(input); input = ""
        }
    }

    BackHandler(enabled = showChats) { showChats = false }

    Box(Modifier.fillMaxSize().background(C.screen)) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            TopBar(
                title = current?.title ?: "Lume",
                status = when {
                    !vm.aiReady -> "IA desativada" to C.muted
                    vm.thinking -> "Pensando…" to Amber
                    else -> "Pronta para ajudar" to Success
                },
                hasChat = current != null,
                chatCount = vm.chats.size,
                elevated = scrolled,
                onBack = { vm.screen = Screen.Home },
                onChats = { showChats = true },
                onNew = { vm.newChat(); input = "" },
                onRename = { toRename = current },
                onDelete = { toDelete = current },
            )

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().widthIn(max = MaxContent),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (vm.messages.isEmpty() && !vm.thinking) item(key = "empty") {
                        EmptyChat(vm, onSuggestion = { vm.send(it) }, onOpen = { vm.openChat(it.id) }, onAll = { showChats = true })
                    }
                    items(vm.messages, key = { "${it.id}-${it.createdAt}" }) { m ->
                        val fresh = m.createdAt > openedAt
                        Box(Modifier.animateItem()) {
                            if (m.role == "user") UserBubble(m.text, fresh)
                            else AssistantMessage(vm, m.text, fresh, time = m.createdAt)
                        }
                    }
                    if (vm.thinking) item(key = "thinking") {
                        val partial = vm.streamingText
                        if (!partial.isNullOrBlank()) AssistantMessage(vm, partial, fresh = false, streaming = true)
                        else Thinking(vm)
                    }
                }

                // Voltar para a última mensagem quando você rolou para cima.
                androidx.compose.animation.AnimatedVisibility(
                    visible = notAtBottom && vm.messages.isNotEmpty(),
                    enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut() + scaleOut(targetScale = 0.6f),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(C.card).border(0.5.dp, C.glassBorder, CircleShape)
                            .clickable { scope.launch { if (total > 0) listState.animateScrollToItem(total - 1) } },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.KeyboardArrowDown, "Ir para o fim", tint = C.text) }
                }
            }

            Composer(
                value = input, onValueChange = { input = it },
                placeholder = if (current == null) "Pergunte qualquer coisa…" else "Mensagem para a Lume",
                thinking = vm.thinking,
                onSend = ::submit, onVoice = ::mic, onStop = vm::cancelAnswer,
                dictating = dictation.active, partial = dictation.partial, level = dictation.level,
            )
        }

        // Painel com todos os chats, deslizando da esquerda.
        AnimatedVisibility(visible = showChats, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showChats = false }
            )
        }
        AnimatedVisibility(
            visible = showChats,
            enter = slideInHorizontally(spring(dampingRatio = 0.92f, stiffness = 700f)) { -it },
            exit = slideOutHorizontally(tween(200)) { -it },
        ) {
            ChatsPanel(
                vm,
                onClose = { showChats = false },
                onNew = { vm.newChat(); input = ""; showChats = false },
                onOpen = { vm.openChat(it.id); showChats = false },
                onRename = { toRename = it },
                onDelete = { toDelete = it },
            )
        }
    }

    toDelete?.let { chat ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Apagar este chat?") },
            text = { Text("“${chat.title}” e todas as mensagens dele serão apagados. O que a Lume aprendeu sobre você continua salvo.") },
            confirmButton = { TextButton(onClick = { vm.deleteChat(chat.id); toDelete = null }) { Text("Apagar", color = Warn) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } }
        )
    }
    toRename?.let { chat ->
        var name by remember(chat.id) { mutableStateOf(chat.title) }
        AlertDialog(
            onDismissRequest = { toRename = null },
            title = { Text("Renomear chat") },
            text = {
                TextField(
                    value = name, onValueChange = { name = it.take(60) }, singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent)
                )
            },
            confirmButton = { TextButton(onClick = { vm.renameChat(chat.id, name); toRename = null }, enabled = name.isNotBlank()) { Text("Salvar") } },
            dismissButton = { TextButton(onClick = { toRename = null }) { Text("Cancelar") } }
        )
    }
}

// ---------------------------------------------------------------- Barra de cima

@Composable
private fun TopBar(
    title: String, status: Pair<String, Color>, hasChat: Boolean, chatCount: Int, elevated: Boolean,
    onBack: () -> Unit, onChats: () -> Unit, onNew: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit,
) {
    val line by animateColorAsState(if (elevated) C.text.copy(alpha = 0.08f) else Color.Transparent, label = "line")
    var menu by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", onBack)
            Spacer(Modifier.width(10.dp))
            LumeOrb(34.dp)
            Column(Modifier.weight(1f).padding(start = 10.dp, end = 6.dp)) {
                AnimatedContent(title, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "title") {
                    Text(it, fontSize = 17.sp, color = C.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(status.second))
                    Text("  ${status.first}", fontSize = 12.sp, color = C.muted, maxLines = 1)
                }
            }
            Box {
                RoundButton(IconChats, "Seus chats", onChats)
                if (chatCount > 0) Text(
                    if (chatCount > 99) "99+" else "$chatCount",
                    color = Color(0xFF1A1300), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopEnd).clip(CircleShape).background(Amber).padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            RoundButton(IconCompose, "Novo chat", onNew)
            if (hasChat) {
                Spacer(Modifier.width(8.dp))
                Box {
                    RoundButton(Icons.Default.MoreVert, "Mais opções") { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Renomear") }, leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = { menu = false; onRename() }
                        )
                        DropdownMenuItem(
                            text = { Text("Apagar chat", color = Warn) }, leadingIcon = { Icon(Icons.Default.Delete, null, tint = Warn) },
                            onClick = { menu = false; onDelete() }
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
    }
}

@Composable
internal fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(C.text.copy(alpha = 0.07f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, tint = C.text, modifier = Modifier.size(21.dp)) }
}

/** O "sol" da Lume: um círculo âmbar com brilho. Pulsa enquanto ela pensa. */
@Composable
fun LumeOrb(size: Dp, pulsing: Boolean = false) {
    val t = rememberInfiniteTransition(label = "orb")
    val s by t.animateFloat(
        0.88f, 1.08f, infiniteRepeatable(tween(850, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s"
    )
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(size).graphicsLayer { val k = if (pulsing) s * 1.15f else 1.15f; scaleX = k; scaleY = k }
                .background(Brush.radialGradient(listOf(Amber.copy(alpha = 0.35f), Color.Transparent)), CircleShape)
        )
        Box(
            Modifier.size(size * 0.72f).graphicsLayer { val k = if (pulsing) s else 1f; scaleX = k; scaleY = k }
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFFFFD98A), Amber, Color(0xFFFF8A3D))))
        )
    }
}

// ---------------------------------------------------------------- Chat vazio

@Composable
private fun EmptyChat(vm: LumeViewModel, onSuggestion: (String) -> Unit, onOpen: (Chat) -> Unit, onAll: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        AppearIn(0) { LumeOrb(64.dp, pulsing = false) }
        Spacer(Modifier.height(14.dp))
        AppearIn(1) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = C.text)) { append("Oi${vm.firstName?.let { ", $it" } ?: ""}!\n") }
                    withStyle(SpanStyle(color = C.muted)) { append("Como posso ajudar hoje?") }
                },
                fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold
            )
        }
        if (!vm.aiReady) {
            Spacer(Modifier.height(14.dp))
            Text(
                "A IA ainda não está ativada nesta versão. Veja se há atualização em Configurações › Atualizações.",
                color = C.accentText, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Amber.copy(alpha = 0.12f)).padding(14.dp)
            )
        }

        SectionTitle("Experimente", top = 24.dp)
        // Grade de 2 colunas (3 em telas largas).
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = if (maxWidth > 560.dp) 3 else 2
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                suggestions.chunked(cols).forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEachIndexed { c, s ->
                            Box(Modifier.weight(1f)) { AppearIn(2 + r * cols + c) { SuggestionCard(s) { onSuggestion(s.prompt) } } }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        if (vm.chats.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recentes", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Row(
                    Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onAll).padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Ver todos", color = C.accentText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = C.accentText, modifier = Modifier.size(18.dp))
                }
            }
            AppearIn(9) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.card)) {
                    val recent = vm.chats.take(4)
                    recent.forEachIndexed { i, c ->
                        ChatRow(c, onClick = { onOpen(c) })
                        if (i < recent.lastIndex) Box(Modifier.padding(start = 62.dp).fillMaxWidth().height(0.5.dp).background(C.text.copy(alpha = 0.08f)))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, top: Dp = 0.dp) =
    Text(text, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = top, bottom = 10.dp))

@Composable
private fun SuggestionCard(s: Suggestion, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.card)
            .border(0.5.dp, C.text.copy(alpha = 0.06f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(14.dp)
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(s.tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) { Text(s.emoji, fontSize = 18.sp) }
        Spacer(Modifier.height(14.dp))
        Text(s.title, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(s.hint, color = C.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ChatRow(c: Chat, selected: Boolean = false, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) Amber.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = if (trailing != null) 2.dp else 12.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
                .background(if (selected) Amber.copy(alpha = 0.3f) else C.text.copy(alpha = 0.07f)),
            contentAlignment = Alignment.Center
        ) { Icon(IconBubble, null, tint = if (selected) Amber else C.muted, modifier = Modifier.size(18.dp)) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(c.title, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(whenText(c.updatedAt), color = C.muted, fontSize = 12.sp)
        }
        if (trailing != null) trailing() else Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = C.muted)
    }
}

// ---------------------------------------------------------------- Mensagens

/** Entrada animada de uma mensagem nova (cresce do canto de onde ela vem). */
private fun Modifier.arrive(a: Animatable<Float, *>, fromRight: Boolean) = graphicsLayer {
    val v = a.value
    alpha = v.coerceIn(0f, 1f)
    val s = 0.9f + 0.1f * v
    scaleX = s; scaleY = s
    translationY = (1f - v) * 30f
    transformOrigin = TransformOrigin(if (fromRight) 1f else 0f, 1f)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserBubble(text: String, fresh: Boolean) {
    val a = remember { Animatable(if (fresh) 0f else 1f) }
    LaunchedEffect(Unit) { if (fresh) a.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 700f)) }
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().arrive(a, true), horizontalArrangement = Arrangement.End) {
        Text(
            text, color = Color(0xFF1A1300), fontSize = 16.sp, lineHeight = 22.sp,
            modifier = Modifier.padding(start = 48.dp).widthIn(max = 520.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFFFC44D), Amber)))
                .combinedClickable(onClick = {}, onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    clipboard.setText(AnnotatedString(text))
                })
                .padding(horizontal = 16.dp, vertical = 11.dp)
        )
    }
}

@Composable
private fun AssistantMessage(vm: LumeViewModel, raw: String, fresh: Boolean, streaming: Boolean = false, time: Long? = null) {
    val a = remember { Animatable(if (fresh) 0f else 1f) }
    LaunchedEffect(Unit) { if (fresh) a.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 600f)) }
    val clipboard = LocalClipboardManager.current
    val text = remember(raw) { stripTags(raw) }
    val accent = C.accentText
    val codeBg = C.text.copy(alpha = 0.08f)
    val styled = remember(text, accent, codeBg) { markdown(text, accent, codeBg) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1600); copied = false } }

    Row(Modifier.fillMaxWidth().arrive(a, false)) {
        LumeOrb(28.dp, pulsing = streaming)
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 3.dp)) {
            SelectionContainer {
                Text(styled, color = C.text, fontSize = 16.sp, lineHeight = 23.sp)
            }
            if (!streaming) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                        clipboard.setText(AnnotatedString(text)); copied = true
                        if (Build.VERSION.SDK_INT < 33) vm.toast = "Copiado"
                    }.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (copied) IconCheck else IconCopy, null, tint = if (copied) Success else C.muted, modifier = Modifier.size(15.dp))
                    Text(if (copied) "  Copiado" else "  Copiar", color = C.muted, fontSize = 12.sp)
                }
                if (time != null) Text("  ·  ${whenText(time)}", color = C.muted.copy(alpha = 0.7f), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Thinking(vm: LumeViewModel) {
    var secs by remember { mutableStateOf(0) }
    LaunchedEffect(vm.thinkingSince) {
        while (true) { secs = ((System.currentTimeMillis() - vm.thinkingSince) / 1000).toInt(); delay(500) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        LumeOrb(28.dp, pulsing = true)
        Spacer(Modifier.width(10.dp))
        TypingDots()
        if (secs >= 2) Text("  ${secs}s", color = C.muted, fontSize = 13.sp)
    }
}

@Composable
private fun TypingDots() {
    val t = rememberInfiniteTransition(label = "dots")
    Row(
        Modifier.clip(RoundedCornerShape(18.dp)).background(C.card).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        repeat(3) { i ->
            val y by t.animateFloat(
                0f, 1f,
                infiniteRepeatable(tween(480, delayMillis = i * 130, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "dot$i"
            )
            Box(
                Modifier.size(7.dp).graphicsLayer { translationY = -y * 6f; alpha = 0.4f + y * 0.6f }
                    .clip(CircleShape).background(C.text)
            )
        }
    }
}

// ---------------------------------------------------------------- Caixa de mensagem

@Composable
private fun Composer(
    value: String, onValueChange: (String) -> Unit, placeholder: String, thinking: Boolean,
    onSend: () -> Unit, onVoice: () -> Unit, onStop: () -> Unit,
    dictating: Boolean = false, partial: String = "", level: Float = 0f,
) {
    val canSend = (value.isNotBlank() || partial.isNotBlank()) && !thinking
    val sendBg by animateColorAsState(
        when { thinking -> C.text; canSend -> Amber; else -> C.text.copy(alpha = 0.12f) }, tween(180), label = "send"
    )
    Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.widthIn(max = MaxContent).fillMaxWidth()
                .clip(RoundedCornerShape(28.dp)).background(C.card)
                .border(0.5.dp, C.text.copy(alpha = 0.1f), RoundedCornerShape(28.dp))
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(Modifier.weight(1f).heightIn(min = 44.dp).padding(vertical = 11.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && partial.isEmpty())
                    Text(if (dictating) "Pode falar… eu espero" else placeholder, color = C.muted, fontSize = 16.sp, maxLines = 1)
                BasicTextField(
                    value = value, onValueChange = onValueChange, maxLines = 6,
                    visualTransformation = com.lume.launcher.voice.partialTransformation(partial, C.muted),
                    textStyle = TextStyle(color = C.text, fontSize = 16.sp, lineHeight = 22.sp),
                    cursorBrush = SolidColor(Amber),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val micScale by androidx.compose.animation.core.animateFloatAsState(if (dictating) 1f + level * 0.2f else 1f, label = "mic")
            Box(
                Modifier.size(44.dp).graphicsLayer { scaleX = micScale; scaleY = micScale }.clip(CircleShape)
                    .background(if (dictating) Amber.copy(alpha = 0.22f) else Color.Transparent).clickable(onClick = onVoice),
                contentAlignment = Alignment.Center
            ) { Icon(MicIcon, if (dictating) "Parar de ditar" else "Ditar", tint = if (dictating) C.accentText else C.text.copy(alpha = 0.8f), modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(4.dp))
            // Enviar (âmbar quando há texto) vira "parar" enquanto a Lume responde.
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(sendBg)
                    .clickable(enabled = thinking || canSend) { if (thinking) onStop() else onSend() },
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(thinking, transitionSpec = { scaleIn() + fadeIn() togetherWith scaleOut() + fadeOut() }, label = "sendIcon") { busy ->
                    if (busy) Icon(IconStop, "Parar resposta", tint = C.card, modifier = Modifier.size(18.dp))
                    else Icon(
                        IconArrowUp, "Enviar",
                        tint = if (canSend) Color(0xFF1A1300) else C.muted, modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Painel de chats

@Composable
private fun ChatsPanel(
    vm: LumeViewModel, onClose: () -> Unit, onNew: () -> Unit, onOpen: (Chat) -> Unit,
    onRename: (Chat) -> Unit, onDelete: (Chat) -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val shown = remember(vm.chats, q) { vm.chats.filter { q.isBlank() || it.title.contains(q.trim(), ignoreCase = true) } }
    val groups = remember(shown) { shown.groupBy { groupOf(it.updatedAt) }.toList().sortedBy { it.first.ordinal } }
    BoxWithConstraints(Modifier.fillMaxHeight()) {
        Column(
            Modifier.fillMaxHeight().width(minOf(maxWidth * 0.86f, 360.dp))
                .clip(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp))
                .background(if (C.dark) Color(0xFF14161D) else Color(0xFFF4F5F8))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                .systemBarsPadding()
                .padding(horizontal = 14.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Seus chats", color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                RoundButton(Icons.Default.Close, "Fechar", onClose)
            }
            // Busca
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.text.copy(alpha = 0.07f))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, null, tint = C.muted, modifier = Modifier.size(20.dp))
                Box(Modifier.weight(1f).padding(start = 8.dp)) {
                    if (q.isEmpty()) Text("Buscar chats", color = C.muted, fontSize = 15.sp)
                    BasicTextField(
                        q, { q = it }, singleLine = true,
                        textStyle = TextStyle(color = C.text, fontSize = 15.sp), cursorBrush = SolidColor(Amber),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (q.isNotEmpty()) Icon(Icons.Default.Close, "Limpar", tint = C.muted, modifier = Modifier.size(18.dp).clickable { q = "" })
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Amber)
                    .clickable(onClick = onNew).padding(vertical = 13.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Add, null, tint = Color(0xFF1A1300), modifier = Modifier.size(20.dp))
                Text("  Novo chat", color = Color(0xFF1A1300), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
            Spacer(Modifier.height(8.dp))
            if (shown.isEmpty()) Text(
                if (q.isBlank()) "Nenhum chat ainda. Mande uma mensagem e ela vira o seu primeiro chat." else "Nenhum chat com “$q”.",
                color = C.muted, fontSize = 14.sp, modifier = Modifier.padding(vertical = 16.dp, horizontal = 4.dp)
            )
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                groups.forEach { (group, list) ->
                    item(key = "h-${group.name}") {
                        Text(
                            group.label, color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.animateItem().padding(start = 6.dp, top = 14.dp, bottom = 6.dp)
                        )
                    }
                    items(list, key = { it.id }) { c ->
                        var menu by remember { mutableStateOf(false) }
                        Box(Modifier.animateItem().padding(vertical = 2.dp).clip(RoundedCornerShape(16.dp))) {
                            ChatRow(c, selected = c.id == vm.chatId, onClick = { onOpen(c) }) {
                                Box {
                                    Box(
                                        Modifier.size(40.dp).clip(CircleShape).clickable { menu = true },
                                        contentAlignment = Alignment.Center
                                    ) { Icon(Icons.Default.MoreVert, "Opções do chat", tint = C.muted, modifier = Modifier.size(20.dp)) }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Renomear") }, leadingIcon = { Icon(Icons.Default.Edit, null) },
                                            onClick = { menu = false; onRename(c) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Apagar", color = Warn) }, leadingIcon = { Icon(Icons.Default.Delete, null, tint = Warn) },
                                            onClick = { menu = false; onDelete(c) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class Group(val label: String) { Today("HOJE"), Yesterday("ONTEM"), Week("ÚLTIMOS 7 DIAS"), Older("MAIS ANTIGOS") }

private fun groupOf(ms: Long): Group {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when {
        d == today -> Group.Today
        d == today.minusDays(1) -> Group.Yesterday
        d.isAfter(today.minusDays(7)) -> Group.Week
        else -> Group.Older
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
        delay(index.coerceAtMost(12) * 35L)
        a.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
    }
    Box(Modifier.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 28f }) { content() }
}

// ---------------------------------------------------------------- Texto formatado

private val TAGS = Regex("""\[\[.*?]]""", RegexOption.DOT_MATCHES_ALL)
private val OPEN_TAG = Regex("""\[\[[^]]*$""")

/** Esconde as marcações internas da Lume ([[acao:…]] etc.), inclusive as que ainda estão chegando. */
internal fun stripTags(s: String) = s.replace(TAGS, "").replace(OPEN_TAG, "").trim()

/** Markdown simples das respostas: títulos, listas, **negrito**, *itálico* e `código`. */
internal fun markdown(src: String, accent: Color, codeBg: Color): AnnotatedString = buildAnnotatedString {
    val lines = src.lines()
    lines.forEachIndexed { i, rawLine ->
        var line = rawLine.trimEnd()
        val heading = Regex("^#{1,6}\\s+").find(line)
        when {
            heading != null -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp)) { inline(line.substring(heading.range.last + 1), accent, codeBg) }
            }
            Regex("^\\s*[-*•]\\s+").containsMatchIn(line) -> {
                val indent = line.takeWhile { it == ' ' }.length / 2
                line = line.replaceFirst(Regex("^\\s*[-*•]\\s+"), "")
                append("    ".repeat(indent))
                withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) { append("•  ") }
                inline(line, accent, codeBg)
            }
            Regex("^\\s*\\d+[.)]\\s+").containsMatchIn(line) -> {
                val m = Regex("^\\s*(\\d+)[.)]\\s+").find(line)!!
                withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) { append("${m.groupValues[1]}.  ") }
                inline(line.substring(m.range.last + 1), accent, codeBg)
            }
            else -> inline(line, accent, codeBg)
        }
        if (i < lines.lastIndex) append("\n")
    }
}

private fun AnnotatedString.Builder.inline(s: String, accent: Color, codeBg: Color) {
    var i = 0
    while (i < s.length) {
        when {
            s.startsWith("**", i) && s.indexOf("**", i + 2) > i + 2 -> {
                val end = s.indexOf("**", i + 2)
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(s.substring(i + 2, end)) }
                i = end + 2
            }
            s[i] == '`' && s.indexOf('`', i + 1) > i + 1 -> {
                val end = s.indexOf('`', i + 1)
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg, fontSize = 14.sp)) { append(" ${s.substring(i + 1, end)} ") }
                i = end + 1
            }
            (s[i] == '*' || s[i] == '_') && i + 1 < s.length && s[i + 1] != ' ' && s.indexOf(s[i], i + 1) > i + 1 &&
                (i == 0 || !s[i - 1].isLetterOrDigit()) -> {
                val end = s.indexOf(s[i], i + 1)
                withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) { append(s.substring(i + 1, end)) }
                i = end + 1
            }
            else -> { append(s[i]); i++ }
        }
    }
}

// ---------------------------------------------------------------- Ícones

internal fun pathIcon(name: String, d: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.White)).build()

private val IconChats by lazy { pathIcon("chats", "M21,6h-2v9H6v2c0,0.55 0.45,1 1,1h11l4,4V7c0,-0.55 -0.45,-1 -1,-1zM17,12V3c0,-0.55 -0.45,-1 -1,-1H3c-0.55,0 -1,0.45 -1,1v14l4,-4h10c0.55,0 1,-0.45 1,-1z") }
private val IconCompose by lazy { pathIcon("compose", "M5,3C3.9,3 3,3.9 3,5v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2v-7h-2v7H5V5h7V3H5zM19.5,2.5l2,2L12,14h-2v-2L19.5,2.5z") }
private val IconBubble by lazy { pathIcon("bubble", "M20,2H4c-1.1,0 -2,0.9 -2,2v18l4,-4h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2z") }
private val IconCopy by lazy { pathIcon("copy", "M16,1H4c-1.1,0 -2,0.9 -2,2v14h2V3h12V1zM19,5H8c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h11c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2zM19,21H8V7h11v14z") }
internal val IconCheck by lazy { pathIcon("check", "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z") }
private val IconStop by lazy { pathIcon("stop", "M6,6h12v12H6z") }
private val IconArrowUp by lazy { pathIcon("up", "M4,12l1.41,1.41L11,7.83V20h2V7.83l5.58,5.59L20,12l-8,-8 -8,8z") }
