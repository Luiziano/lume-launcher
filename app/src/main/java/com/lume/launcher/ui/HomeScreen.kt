package com.lume.launcher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import com.lume.launcher.UpdateState
import com.lume.launcher.data.Usage
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ptBR = Locale("pt", "BR")
private const val PAGES = 2

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(vm: LumeViewModel, onVoice: () -> Unit) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    val pager = rememberPagerState(pageCount = { PAGES })
    // Carrossel automático: passa sozinho a cada 5s, pausa enquanto o usuário arrasta.
    LaunchedEffect(pager.currentPage, pager.isScrollInProgress) {
        if (!pager.isScrollInProgress) {
            delay(5_000)
            pager.animateScrollToPage((pager.currentPage + 1) % PAGES)
        }
    }
    var drag by remember { mutableStateOf(0f) }
    val onWall = rememberOnWallpaper()

    Box(
        Modifier.fillMaxSize()
            .background(C.scrim)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = { if (drag < -120f) vm.screen = Screen.Drawer },
                    onVerticalDrag = { _, d -> drag += d }
                )
            }
            .systemBarsPadding()
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { vm.screen = Screen.Settings }) {
                    Icon(Icons.Default.Settings, "Configurações", tint = onWall.copy(alpha = 0.85f))
                }
            }
            UpdateBanner(vm)

            Spacer(Modifier.weight(0.8f))

            HorizontalPager(
                state = pager,
                pageSpacing = 16.dp,
                modifier = Modifier.fillMaxWidth().height(310.dp)
            ) { page ->
                when (page) {
                    0 -> GreetingCard(now, vm.firstName)
                    else -> UsageCard(vm)
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(PAGES) { i ->
                    val selected = pager.currentPage == i
                    val w by animateDpAsState(if (selected) 18.dp else 6.dp, label = "dot")
                    val c by animateColorAsState(if (selected) onWall else onWall.copy(alpha = 0.35f), label = "dotc")
                    Box(Modifier.padding(horizontal = 3.dp).height(6.dp).width(w).clip(CircleShape).background(c))
                }
            }

            Spacer(Modifier.weight(1f))

            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                    .background(C.glass)
                    .border(0.5.dp, C.glassBorder, RoundedCornerShape(26.dp))
                    .clickable { vm.screen = Screen.Chat }
                    .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(Amber))
                Spacer(Modifier.width(10.dp))
                Text("Pergunte à Lume", color = C.muted, fontSize = 15.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = onVoice) { Icon(MicIcon, "Falar", tint = C.text) }
            }
            Column(
                Modifier.fillMaxWidth().clickable { vm.screen = Screen.Drawer }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.KeyboardArrowUp, null, tint = onWall.copy(alpha = 0.8f))
                Text("deslize para ver os apps", color = onWall.copy(alpha = 0.8f), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Glass(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Column(
        modifier.clip(shape).background(C.glass).border(0.5.dp, C.glassBorder, shape).padding(22.dp),
        content = content
    )
}

@Composable
private fun GreetingCard(now: LocalDateTime, name: String?) {
    val h = now.hour
    val (greet, phrases) = when (h) {
        in 5..11 -> "Bom dia" to listOf(
            "Um dia leve começa com uma coisa de cada vez.",
            "Respire fundo: hoje é um ótimo dia para começar.",
            "Beba um copo d'água e vá com calma.",
        )
        in 12..17 -> "Boa tarde" to listOf(
            "Metade do dia feita. Que tal uma pausa curta?",
            "Foque no que importa e deixe o resto para depois.",
            "Levante, alongue e volte com energia.",
        )
        else -> "Boa noite" to listOf(
            "Hora de desacelerar. Menos tela, mais descanso.",
            "Você fez o que deu hoje, e está tudo bem.",
            "Que tal deixar o celular de lado e dormir bem?",
        )
    }
    val phrase = phrases[now.dayOfYear % phrases.size]
    val night = h !in 5..17
    Glass(Modifier.fillMaxSize()) {
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(12.dp).clip(CircleShape)
                    .background(if (night) Color(0xFFB9C3FF) else Amber)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                now.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", ptBR)).replaceFirstChar { it.uppercase() },
                color = C.muted, fontSize = 14.sp, fontWeight = FontWeight.Medium
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            greet + (name?.let { ",\n$it" } ?: ""),
            color = C.text, fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(14.dp))
        Text(phrase, color = C.muted, fontSize = 15.sp, lineHeight = 21.sp)
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun UsageCard(vm: LumeViewModel) {
    val ctx = LocalContext.current
    Glass(Modifier.fillMaxSize()) {
        Text("Tempo de uso", color = C.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        if (!vm.hasUsageAccess) {
            Spacer(Modifier.weight(1f))
            Text("Use o celular com mais consciência", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 25.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                "Permita o acesso ao uso para ver seu tempo de tela. Os dados ficam só no celular.",
                color = C.muted, fontSize = 13.sp, lineHeight = 18.sp
            )
            Spacer(Modifier.height(10.dp))
            Button(onClick = { Usage.openSettings(ctx) }) { Text("Permitir acesso") }
            Text(
                "Apareceu “Acesso negado”? Toque aqui: Informações do app → ⋮ → Permitir configurações restritas. Depois toque em Permitir acesso de novo.",
                color = C.accentText, fontSize = 12.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(top = 8.dp).clickable { com.lume.launcher.data.Apps.openInfo(ctx, ctx.packageName) }
            )
            Spacer(Modifier.weight(1f))
            return@Glass
        }
        val s = vm.usage
        if (s == null) {
            Spacer(Modifier.weight(1f))
            Text("Calculando…", color = C.muted)
            Spacer(Modifier.weight(1f))
            return@Glass
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(Usage.format(s.today), color = C.text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
                if (s.yesterday > 0) {
                    val diff = ((s.today - s.yesterday) * 100 / s.yesterday).toInt()
                    Text(
                        "hoje · " + if (diff <= 0) "${diff}% que ontem" else "+$diff% que ontem",
                        color = if (diff <= 0) Success else Warn, fontSize = 12.sp
                    )
                } else Text("hoje", color = C.muted, fontSize = 12.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Usage.format(s.week), color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("na semana", color = C.muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        val max = (s.days.maxOrNull() ?: 0L).coerceAtLeast(1L)
        Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            s.days.forEachIndexed { i, d ->
                Box(
                    Modifier.weight(1f)
                        .fillMaxHeight((d.toFloat() / max).coerceIn(0.05f, 1f))
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (i == s.days.lastIndex) Amber else C.text.copy(alpha = 0.16f))
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            s.dayLabels.forEach {
                Text(it, color = C.muted, fontSize = 10.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        Spacer(Modifier.weight(1f))
        s.top.take(2).forEach { (label, ms) ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(label, color = C.text, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
                Text(Usage.format(ms), color = C.muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun UpdateBanner(vm: LumeViewModel) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(20.dp)
    when (val u = vm.update) {
        is UpdateState.Available -> Row(
            Modifier.fillMaxWidth().clip(shape).background(C.glass).border(0.5.dp, C.glassBorder, shape)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Nova versão ${u.release.version}", color = C.accentText, fontWeight = FontWeight.Medium)
                Text("Toque para atualizar a Lume", fontSize = 12.sp, color = C.muted)
            }
            Button(onClick = { vm.startUpdate(ctx) }) { Text("Atualizar") }
        }
        is UpdateState.Downloading -> Column(
            Modifier.fillMaxWidth().clip(shape).background(C.glass).border(0.5.dp, C.glassBorder, shape).padding(16.dp)
        ) {
            Text("Baixando versão ${u.release.version}… ${(u.progress * 100).toInt()}%", color = C.text)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { u.progress }, modifier = Modifier.fillMaxWidth())
        }
        UpdateState.Idle -> Unit
    }
}
