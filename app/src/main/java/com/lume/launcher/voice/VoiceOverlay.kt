package com.lume.launcher.voice

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
private val IconStop by lazy { pathIcon("stop", "M6,6h12v12H6z") }
private val IconChat by lazy { pathIcon("chat", "M20,2H4c-1.1,0 -2,0.9 -2,2v18l4,-4h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2z") }

/** A janela da Lume por cima de qualquer app: cartão embaixo, com a conversa e o ditado. */
@Composable
fun VoiceOverlay(vm: LumeViewModel, ui: AssistActivity) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 420f)) }
    BackHandler { ui.close() }
    val d = ui.dictation
    val sp = ui.speaker

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.38f * appear.value.coerceIn(0f, 1f)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { ui.close() },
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

            // Cabeçalho: estado + modo conversa + fechar
            Row(verticalAlignment = Alignment.CenterVertically) {
                LumeOrb(34.dp, pulsing = d.active || vm.thinking || sp.speaking)
                Column(Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(
                        when {
                            sp.preparing -> "Preparando a voz…"
                            sp.speaking -> "Falando…"
                            vm.thinking -> "Pensando…"
                            d.active && d.speaking -> "Ouvindo você…"
                            d.active -> "Ouvindo · pode pausar, eu espero"
                            else -> "Lume"
                        },
                        color = C.muted, fontSize = 14.sp, fontWeight = FontWeight.Medium
                    )
                }
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(if (ui.handsFree) Amber.copy(alpha = 0.18f) else C.text.copy(alpha = 0.06f))
                        .clickable { ui.toggleHandsFree() }.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(if (ui.handsFree) "Conversa ✓" else "Conversa", color = if (ui.handsFree) C.accentText else C.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.size(8.dp))
                RoundButton(Icons.Default.Close, "Fechar") { ui.close() }
            }

            // Última pergunta enviada + resposta
            if (lastUser != null) {
                Spacer(Modifier.height(12.dp))
                Text(lastUser.text, color = C.muted, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 3)
            }
            if (!answer.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(end = 6.dp)) {
                    Text(markdown(stripTags(answer), C.accentText, C.text.copy(alpha = 0.08f)), color = C.text, fontSize = 17.sp, lineHeight = 24.sp)
                }
            } else if (lastUser == null) {
                Spacer(Modifier.height(10.dp))
                Text("Como posso ajudar?", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
            if (sp.speaking) Text(
                "■  Parar de falar", color = C.accentText, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).clickable { ui.stopSpeaking() }.padding(4.dp)
            )
            ui.hint?.let { Spacer(Modifier.height(8.dp)); Text(it, color = C.muted, fontSize = 13.sp, lineHeight = 18.sp) }
            d.error?.let { if (!d.active) { Spacer(Modifier.height(6.dp)); Text(it, color = C.muted, fontSize = 13.sp) } }

            Spacer(Modifier.height(14.dp))
            Composer(vm, ui)

            AnimatedVisibility(visible = vm.chatId != null && !vm.thinking && !d.active, enter = fadeIn(), exit = fadeOut()) {
                Row(
                    Modifier.padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).clickable { ui.openInChat() }.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(IconChat, null, tint = C.accentText, modifier = Modifier.size(16.dp))
                    Text("  Continuar no chat", color = C.accentText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/** Caixa do ditado: o texto vai aparecendo enquanto você fala (o trecho em cinza ainda está sendo ouvido). */
@Composable
private fun Composer(vm: LumeViewModel, ui: AssistActivity) {
    val d = ui.dictation
    val canSend = (ui.draft.isNotBlank() || d.partial.isNotBlank()) && !vm.thinking
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.weight(1f).clip(RoundedCornerShape(24.dp))
                .background(if (d.active) Amber.copy(alpha = 0.09f) else C.text.copy(alpha = 0.07f))
                .padding(horizontal = 16.dp, vertical = 13.dp)
        ) {
            if (ui.draft.isEmpty() && d.partial.isEmpty())
                Text(if (d.active) "Pode falar… eu espero você terminar" else "Fale ou digite para a Lume", color = C.muted, fontSize = 16.sp)
            BasicTextField(
                value = ui.draft, onValueChange = { ui.draft = it },
                textStyle = TextStyle(color = C.text, fontSize = 17.sp, lineHeight = 23.sp),
                cursorBrush = SolidColor(Amber),
                visualTransformation = partialTransformation(d.partial, C.muted),
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
        }
        // Microfone: pulsa com a voz enquanto ouve. Tocar de novo desliga.
        val pulse by animateFloatAsState(if (d.active) 1f + d.level * 0.25f else 1f, spring(stiffness = 900f), label = "mic")
        Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
            if (d.active) Box(
                Modifier.size(46.dp).graphicsLayer { val k = 1.06f + (pulse - 1f) * 1.4f; scaleX = k; scaleY = k }.clip(CircleShape).background(Amber.copy(alpha = 0.28f))
            )
            Box(
                Modifier.size(46.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }.clip(CircleShape)
                    .background(if (d.active) Amber.copy(alpha = 0.3f) else C.text.copy(alpha = 0.1f))
                    .clickable(enabled = !vm.thinking) { ui.toggleMic() },
                contentAlignment = Alignment.Center
            ) {
                Icon(MicIcon, if (d.active) "Parar de ouvir" else "Falar", tint = if (d.active) C.accentText else C.text, modifier = Modifier.size(23.dp))
            }
        }
        AnimatedVisibility(visible = canSend, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            Box(
                Modifier.size(50.dp).padding(2.dp).clip(CircleShape).background(Amber).clickable { ui.send() },
                contentAlignment = Alignment.Center
            ) { Icon(IconSend, "Enviar", tint = Color(0xFF1A1300), modifier = Modifier.size(23.dp)) }
        }
        if (vm.thinking) Box(
            Modifier.size(50.dp).padding(2.dp).clip(CircleShape).background(C.text).clickable { vm.cancelAnswer() },
            contentAlignment = Alignment.Center
        ) { Icon(IconStop, "Parar resposta", tint = C.card, modifier = Modifier.size(18.dp)) }
    }
}

/** Mostra o trecho ainda sendo ouvido depois do texto, em cinza, sem mexer no texto de verdade. */
fun partialTransformation(partial: String, color: Color) = androidx.compose.ui.text.input.VisualTransformation { text ->
    if (partial.isBlank()) androidx.compose.ui.text.input.TransformedText(text, androidx.compose.ui.text.input.OffsetMapping.Identity)
    else {
        val sep = if (text.text.isEmpty() || text.text.endsWith(" ") || text.text.endsWith("\n")) "" else " "
        val out = androidx.compose.ui.text.buildAnnotatedString {
            append(text)
            pushStyle(androidx.compose.ui.text.SpanStyle(color = color))
            append(sep + partial)
            pop()
        }
        val n = text.text.length
        androidx.compose.ui.text.input.TransformedText(out, object : androidx.compose.ui.text.input.OffsetMapping {
            override fun originalToTransformed(offset: Int) = offset
            override fun transformedToOriginal(offset: Int) = offset.coerceAtMost(n)
        })
    }
}
