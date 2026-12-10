package com.lume.launcher.voice

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.LumeViewModel
import com.lume.launcher.ui.Amber
import com.lume.launcher.ui.C
import com.lume.launcher.ui.LumeOrb
import com.lume.launcher.ui.MicIcon
import com.lume.launcher.ui.RoundButton
import com.lume.launcher.ui.markdown
import com.lume.launcher.ui.pathIcon
import com.lume.launcher.ui.stripTags

private val IconSend by lazy { pathIcon("send", "M4,12l1.41,1.41L11,7.83V20h2V7.83l5.58,5.59L20,12l-8,-8 -8,8z") }

/** A janela da Lume por cima de qualquer app: cartão na parte de baixo, com a pergunta e a resposta. */
@Composable
fun VoiceOverlay(vm: LumeViewModel, ui: AssistActivity) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 420f)) }
    BackHandler { ui.close() }
    val none = remember { MutableInteractionSource() }

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.38f * appear.value.coerceIn(0f, 1f)))
            .clickable(interactionSource = none, indication = null) { ui.close() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier.fillMaxWidth()
                .graphicsLayer { translationY = (1f - appear.value) * 420.dp.toPx(); alpha = appear.value.coerceIn(0f, 1f) }
                .navigationBarsPadding().imePadding()
                .padding(10.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(C.card)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(start = 20.dp, end = 14.dp, top = 16.dp, bottom = 14.dp)
                .animateContentSize(spring(dampingRatio = 0.9f, stiffness = 500f))
        ) {
            val lastUser = vm.messages.lastOrNull { it.role == "user" }
            val answer = vm.streamingText ?: vm.messages.lastOrNull()?.takeIf { it.role == "model" && lastUser != null }?.text

            // Cabeçalho
            Row(verticalAlignment = Alignment.CenterVertically) {
                LumeOrb(34.dp, pulsing = ui.listening || vm.thinking)
                Text(
                    when {
                        ui.listening -> "Ouvindo…"
                        vm.thinking && vm.streamingText.isNullOrBlank() -> "Pensando…"
                        else -> "Lume"
                    },
                    color = C.muted, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 10.dp).weight(1f)
                )
                RoundButton(Icons.Default.Close, "Fechar") { ui.close() }
            }
            Spacer(Modifier.height(10.dp))

            // O que a pessoa disse
            val question = when {
                ui.listening -> ui.heard.ifBlank { "Pode falar…" }
                vm.thinking -> ui.heard.ifBlank { lastUser?.text.orEmpty() }
                else -> lastUser?.text ?: ui.heard
            }
            if (question.isNotBlank()) Text(
                question, color = if (ui.listening && ui.heard.isBlank()) C.muted else C.text,
                fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(end = 6.dp)
            )
            else Text("Como posso ajudar?", color = C.text, fontSize = 21.sp, fontWeight = FontWeight.Medium)

            // Resposta
            if (!ui.listening && !answer.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(end = 6.dp)) {
                    Text(
                        markdown(stripTags(answer), C.accentText, C.text.copy(alpha = 0.08f)),
                        color = C.text, fontSize = 16.sp, lineHeight = 23.sp
                    )
                }
            }
            ui.hint?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = C.muted, fontSize = 13.sp, lineHeight = 18.sp)
            }

            Spacer(Modifier.height(14.dp))
            Composer(vm, ui)

            AnimatedVisibility(visible = vm.chatId != null && !vm.thinking && !ui.listening, enter = fadeIn(), exit = fadeOut()) {
                Text(
                    "Continuar no chat  →", color = C.accentText, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 10.dp, start = 4.dp).clip(RoundedCornerShape(8.dp)).clickable { ui.openInChat() }.padding(4.dp)
                )
            }
        }
    }
}

@Composable
private fun Composer(vm: LumeViewModel, ui: AssistActivity) {
    var text by remember { mutableStateOf("") }
    val send = { if (text.isNotBlank()) { ui.ask(text, byVoice = false); text = "" } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(C.text.copy(alpha = 0.07f)).padding(horizontal = 16.dp, vertical = 13.dp)
        ) {
            if (text.isEmpty()) Text("Digite para a Lume", color = C.muted, fontSize = 15.sp)
            BasicTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = C.text, fontSize = 15.sp),
                cursorBrush = SolidColor(Amber),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        // Microfone: pulsa com a voz enquanto ouve. Com texto digitado vira "enviar".
        val pulse by animateFloatAsState(if (ui.listening) 1f + ui.level * 0.25f else 1f, spring(stiffness = 900f), label = "mic")
        Box(contentAlignment = Alignment.Center) {
            if (ui.listening) Box(
                Modifier.size(50.dp).graphicsLayer { val k = 1.08f + (pulse - 1f) * 1.4f; scaleX = k; scaleY = k }.clip(CircleShape).background(Amber.copy(alpha = 0.28f))
            )
            Box(
                Modifier.size(50.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }.clip(CircleShape)
                    .background(if (vm.thinking) Amber.copy(alpha = 0.4f) else Amber)
                    .clickable(enabled = !vm.thinking) {
                        when {
                            text.isNotBlank() -> send()
                            ui.listening -> ui.stopListening()
                            else -> ui.listen()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(if (text.isNotBlank()) IconSend else MicIcon, if (text.isNotBlank()) "Enviar" else "Falar",
                    tint = Color(0xFF1A1300), modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.width(2.dp))
    }
}
