package com.lume.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import kotlinx.coroutines.delay

private val suggestions = listOf(
    "Me ajude a organizar o meu dia",
    "Lembre que eu acordo às 7h",
    "Ideias rápidas para o jantar",
    "Como posso ser mais produtivo hoje?",
)

@Composable
fun ChatScreen(vm: LumeViewModel, onVoice: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val total = vm.messages.size + if (vm.thinking) 1 else 0
    LaunchedEffect(total, vm.streamingText?.length?.div(80)) { if (total > 0) listState.animateScrollToItem(total - 1) }

    fun submit() { if (input.isNotBlank() && !vm.thinking) { vm.send(input); input = "" } }

    Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.92f)).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.screen = Screen.Home }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(Amber))
            Text("  Lume", fontSize = 20.sp, color = Cream, modifier = Modifier.weight(1f))
            if (vm.messages.isNotEmpty()) IconButton(onClick = { confirmClear = true }) {
                Icon(Icons.Default.Delete, "Limpar conversa", tint = Color.White.copy(alpha = 0.6f))
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (vm.messages.isEmpty()) item {
                Column(Modifier.padding(top = 32.dp, start = 8.dp, end = 8.dp)) {
                    Text("Oi${vm.firstName?.let { ", $it" } ?: ""}! Como posso ajudar hoje?", fontSize = 22.sp, color = Color.White)
                    if (!vm.aiReady) {
                        Spacer(Modifier.height(12.dp))
                        Text("A IA ainda não está ativada nesta versão. Verifique se há atualização.", color = Amber)
                        TextButton(onClick = { vm.screen = Screen.Settings }) { Text("Abrir configurações") }
                    }
                    Spacer(Modifier.height(20.dp))
                    suggestions.forEach { s ->
                        Text(
                            s, color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = 0.08f)).clickable { vm.send(s) }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }
            items(vm.messages, key = { "${it.id}-${it.createdAt}" }) { m -> Bubble(m.role == "user", m.text) }
            if (vm.thinking) item {
                val partial = vm.streamingText
                if (!partial.isNullOrBlank()) Bubble(false, partial)
                else {
                    var secs by remember { mutableStateOf(0) }
                    LaunchedEffect(vm.thinkingSince) {
                        while (true) { secs = ((System.currentTimeMillis() - vm.thinkingSince) / 1000).toInt(); delay(500) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Bubble(false, if (secs < 2) "Pensando…" else "Pensando… ${secs}s", dim = true)
                        TextButton(onClick = vm::cancelAnswer) { Text("Cancelar") }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = input, onValueChange = { input = it },
                placeholder = { Text("Mensagem para a Lume") },
                maxLines = 5,
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.1f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.1f),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f)
            )
            if (input.isBlank()) IconButton(onClick = onVoice) { Icon(MicIcon, "Falar", tint = Color.White) }
            else IconButton(onClick = ::submit, enabled = !vm.thinking) { Icon(Icons.AutoMirrored.Filled.Send, "Enviar", tint = Amber) }
        }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Limpar conversa?") },
        text = { Text("As mensagens serão apagadas. As memórias da Lume sobre você continuam salvas.") },
        confirmButton = { TextButton(onClick = { vm.clearChat(); confirmClear = false }) { Text("Limpar") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } }
    )
}

@Composable
private fun Bubble(mine: Boolean, text: String, dim: Boolean = false) {
    Row(if (dim) Modifier else Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        SelectionContainer {
            Text(
                text,
                color = if (mine) Color(0xFF1A1300) else Color.White.copy(alpha = if (dim) 0.5f else 0.95f),
                fontSize = 16.sp,
                modifier = Modifier.widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (mine) Amber else Panel)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}
