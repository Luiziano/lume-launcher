package com.lume.launcher.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import com.lume.launcher.data.Routine
import com.lume.launcher.routine.Reminders
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ptBR = Locale("pt", "BR")
private val DayLetters = listOf("S", "T", "Q", "Q", "S", "S", "D")
private val DayShort = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")

/** Modelos prontos para montar a rotina com um toque. */
private val Templates = listOf(
    Routine(title = "Acordar", emoji = "🌅", hour = 6, minute = 30),
    Routine(title = "Devocional", emoji = "🙏", hour = 6, minute = 45, duration = 15),
    Routine(title = "Café da manhã", emoji = "☕", hour = 7, minute = 15, duration = 20),
    Routine(title = "Trabalho", emoji = "💼", hour = 8, minute = 0, duration = 480, days = Routine.WEEKDAYS),
    Routine(title = "Beber água", emoji = "💧", hour = 10, minute = 0),
    Routine(title = "Almoço", emoji = "🍽️", hour = 12, minute = 0, duration = 45),
    Routine(title = "Treinar", emoji = "💪", hour = 18, minute = 0, duration = 60, days = 0b0010101, before = 10),
    Routine(title = "Tomar banho", emoji = "🚿", hour = 19, minute = 15, duration = 20),
    Routine(title = "Estudar", emoji = "📚", hour = 20, minute = 0, duration = 60, days = Routine.WEEKDAYS),
    Routine(title = "Remédio", emoji = "💊", hour = 21, minute = 0),
    Routine(title = "Dormir", emoji = "😴", hour = 22, minute = 30, before = 15),
)

private val Emojis = listOf(
    "⏰", "🌅", "🙏", "📖", "☕", "🍽️", "🥗", "💧", "💪", "🏃", "🚴", "🧘",
    "🚿", "🪥", "💼", "💻", "📚", "✏️", "💊", "🧹", "🐶", "📵", "😴", "⛪",
)

/** Cor de fundo suave para o ícone de cada horário (sempre a mesma para o mesmo emoji). */
private val Tints = listOf(
    Color(0xFFFFB020), Color(0xFF4F8BFF), Color(0xFF30B85C), Color(0xFFFF6B8B),
    Color(0xFF9B6BFF), Color(0xFF22B8CF), Color(0xFFFF7A45),
)
private fun tintOf(r: Routine) = Tints[(r.emoji.hashCode() and 0x7fffffff) % Tints.size]

private fun hhmm(min: Int) = "%02d:%02d".format((min / 60) % 24, min % 60)
private fun Routine.time() = hhmm(minuteOfDay)
private fun Routine.endMinute() = minuteOfDay + duration

private fun daysLabel(days: Int): String = when (days) {
    Routine.EVERY_DAY -> "Todo dia"
    Routine.WEEKDAYS -> "Seg a Sex"
    Routine.WEEKEND -> "Fim de semana"
    0 -> "Nenhum dia"
    else -> DayShort.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(", ")
}

private fun inText(min: Int) = when {
    min < 1 -> "agora"
    min < 60 -> "em $min min"
    min % 60 == 0 -> "em ${min / 60} h"
    else -> "em ${min / 60} h ${min % 60} min"
}

private enum class State { Done, Now, Next, Later, Missed, Plain }

/**
 * Tela "Rotina": fica ao lado da tela inicial (deslize para a esquerda).
 * Mostra os horários do dia numa linha do tempo, o que está acontecendo agora e o próximo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutineScreen(vm: LumeViewModel, pager: DrawerDrag) {
    val ctx = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            if (vm.doneDate.isNotEmpty() && vm.doneDate != now.toLocalDate().toString()) vm.loadRoutines()
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    val today = now.toLocalDate()
    var day by remember { mutableStateOf(today) }
    LaunchedEffect(vm.screen) { if (vm.screen != Screen.Routine) day = LocalDate.now() }
    var editing by remember { mutableStateOf<Routine?>(null) }

    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) vm.toast = "Sem permissão de notificação os avisos não aparecem. Dá para ativar nas configurações do app."
    }
    fun save(r: Routine) {
        vm.saveRoutine(r)
        if (r.remind && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val isToday = day == today
    val nowMin = now.hour * 60 + now.minute
    val list = vm.routines.filter { it.on(day.dayOfWeek) }.sortedBy { it.minuteOfDay }
    val nextId = if (isToday) list.firstOrNull { it.minuteOfDay > nowMin && it.id !in vm.doneToday }?.id else null
    fun stateOf(r: Routine): State = when {
        !isToday -> State.Plain
        r.id in vm.doneToday -> State.Done
        nowMin >= r.minuteOfDay && nowMin < maxOf(r.endMinute(), r.minuteOfDay + 15) -> State.Now
        r.id == nextId -> State.Next
        r.minuteOfDay > nowMin -> State.Later
        else -> State.Missed
    }

    Box(
        Modifier.fillMaxSize()
            .background(C.screen)
            // Deslizar para a direita volta para a tela inicial.
            .draggable(rememberDraggableState { pager.drag(it) }, Orientation.Horizontal, onDragStopped = { v -> pager.release(v) })
    ) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 120.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "header") {
                Header(now, onBack = { vm.screen = Screen.Home }, onAdd = { editing = Routine(title = "", emoji = "⏰", hour = (now.hour + 1) % 24, minute = 0) })
            }
            item(key = "summary") {
                Summary(vm, list, isToday, day, nowMin, ::stateOf)
            }
            item(key = "days") {
                DayStrip(today, day) { day = it }
            }
            if (vm.routines.isEmpty()) {
                item(key = "empty") {
                    EmptyRoutine(
                        onTemplate = { editing = it },
                        onAi = {
                            vm.newChat(); vm.screen = Screen.Chat
                            vm.send("Quero montar minha rotina do dia (treino, banho, refeições, sono…). Me pergunte o que precisar e depois crie os horários.")
                        }
                    )
                }
            } else if (list.isEmpty()) {
                item(key = "free") {
                    Column(Modifier.widthIn(max = MaxW).fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("🌿", fontSize = 40.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("Nada marcado para ${day.format(DateTimeFormatter.ofPattern("EEEE", ptBR))}", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text("Dia livre! Toque em + para adicionar um horário.", color = C.muted, fontSize = 13.sp)
                    }
                }
            } else {
                items(list, key = { it.id }) { r ->
                    TimelineRow(
                        r, stateOf(r), nowMin, isLast = r == list.last(), canCheck = isToday,
                        onCheck = { vm.toggleDone(r.id) }, onClick = { editing = r }
                    )
                }
                item(key = "suggest") {
                    val missing = Templates.filter { t -> vm.routines.none { it.title.equals(t.title, true) } }.take(6)
                    if (missing.isNotEmpty()) Column(Modifier.widthIn(max = MaxW).fillMaxWidth().padding(top = 22.dp)) {
                        Text("ADICIONAR RÁPIDO", color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            missing.forEach { t -> Chip("${t.emoji} ${t.title}") { editing = t } }
                        }
                    }
                }
            }
        }

        // Botão grande de adicionar, sempre à mão.
        Row(
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp)
                .clip(RoundedCornerShape(20.dp)).background(Amber)
                .clickable { editing = Routine(title = "", emoji = "⏰", hour = (now.hour + 1) % 24, minute = 0) }
                .padding(start = 16.dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Add, null, tint = Color(0xFF1A1300))
            Spacer(Modifier.width(6.dp))
            Text("Novo horário", color = Color(0xFF1A1300), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }

    editing?.let { r ->
        RoutineSheet(
            initial = r,
            onDismiss = { editing = null },
            onSave = { save(it); editing = null },
            onDelete = { vm.deleteRoutine(r.id); editing = null },
        )
    }
}

private val MaxW = 640.dp

@Composable
private fun Header(now: LocalDateTime, onBack: () -> Unit, onAdd: () -> Unit) {
    Row(Modifier.widthIn(max = MaxW).fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Voltar para o início", onBack)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Rotina", color = C.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(
                now.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", ptBR)).replaceFirstChar { it.uppercase() },
                color = C.muted, fontSize = 13.sp
            )
        }
        RoundButton(Icons.Default.Add, "Novo horário", onAdd)
    }
}

@Composable
private fun Summary(vm: LumeViewModel, list: List<Routine>, isToday: Boolean, day: LocalDate, nowMin: Int, stateOf: (Routine) -> State) {
    val shape = RoundedCornerShape(26.dp)
    val total = list.size
    val done = if (isToday) list.count { it.id in vm.doneToday } else 0
    val progress by animateFloatAsState(if (total == 0) 0f else done.toFloat() / total, spring(stiffness = 300f), label = "progress")
    val current = if (isToday) list.firstOrNull { stateOf(it) == State.Now } else null
    val next = if (isToday) list.firstOrNull { stateOf(it) == State.Next } else null

    Row(
        Modifier.widthIn(max = MaxW).fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(Amber.copy(alpha = 0.22f), C.glass)))
            .border(0.5.dp, C.glassBorder, shape)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
            val track = C.text.copy(alpha = 0.12f)
            Canvas(Modifier.fillMaxSize()) {
                val w = 8.dp.toPx()
                drawArc(track, 0f, 360f, false, style = Stroke(w))
                drawArc(Amber, -90f, 360f * progress, false, style = Stroke(w, cap = StrokeCap.Round))
            }
            Text(
                if (isToday) "$done/$total" else "$total",
                color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            val label = when {
                !isToday -> day.format(DateTimeFormatter.ofPattern("EEEE", ptBR)).replaceFirstChar { it.uppercase() }
                else -> "Hoje"
            }
            Text(label.uppercase(), color = C.accentText, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(
                when {
                    total == 0 -> "Nenhum horário"
                    !isToday -> "$total horário${if (total > 1) "s" else ""} marcado${if (total > 1) "s" else ""}"
                    done == total -> "Tudo feito! 🎉"
                    else -> "$done de $total concluídos"
                },
                color = C.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            val line = when {
                current != null -> "Agora: ${current.emoji} ${current.title}" + if (current.duration > 0) " até ${hhmm(current.endMinute())}" else ""
                next != null -> "Próximo: ${next.emoji} ${next.title} às ${next.time()} · ${inText(next.minuteOfDay - nowMin)}"
                isToday && total > 0 -> "Nada mais por hoje. Descanse! 🌙"
                isToday -> "Toque em + para começar"
                else -> list.firstOrNull()?.let { "Começa com ${it.emoji} ${it.title} às ${it.time()}" } ?: "Dia livre"
            }
            Text(line, color = C.muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp)
        }
    }
    Spacer(Modifier.height(14.dp))
}

/** Os 7 dias da semana atual; toque para ver/planejar outro dia. */
@Composable
private fun DayStrip(today: LocalDate, selected: LocalDate, onSelect: (LocalDate) -> Unit) {
    val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
    Row(Modifier.widthIn(max = MaxW).fillMaxWidth().padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0..6) {
            val d = monday.plusDays(i.toLong())
            val sel = d == selected
            val bg by animateColorAsState(if (sel) Amber else C.glass, label = "day")
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(bg)
                    .then(if (sel) Modifier else Modifier.border(0.5.dp, C.glassBorder, RoundedCornerShape(16.dp)))
                    .clickable { onSelect(d) }
                    .padding(vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val fg = if (sel) Color(0xFF1A1300) else C.text
                Text(DayLetters[i], color = if (sel) fg else C.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text("${d.dayOfMonth}", color = fg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.padding(top = 3.dp).size(4.dp).clip(CircleShape).background(if (d == today) (if (sel) fg else Amber) else Color.Transparent))
            }
        }
    }
}

@Composable
private fun TimelineRow(r: Routine, state: State, nowMin: Int, isLast: Boolean, canCheck: Boolean, onCheck: () -> Unit, onClick: () -> Unit) {
    val tint = tintOf(r)
    val muted = state == State.Done || state == State.Missed
    Row(Modifier.widthIn(max = MaxW).fillMaxWidth().height(IntrinsicSize.Min)) {
        // Hora
        Column(Modifier.width(50.dp).padding(top = 14.dp)) {
            Text(r.time(), color = if (state == State.Now) C.accentText else if (muted) C.muted else C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (r.duration > 0) Text(hhmm(r.endMinute()), color = C.muted, fontSize = 11.sp)
        }
        // Linha do tempo
        Box(Modifier.width(26.dp).fillMaxHeight()) {
            val line = C.text.copy(alpha = 0.12f)
            Canvas(Modifier.fillMaxSize()) {
                val x = size.width / 2
                if (!isLast) drawLine(line, Offset(x, 26.dp.toPx()), Offset(x, size.height + 2.dp.toPx()), 2.dp.toPx())
            }
            val dotColor = when (state) {
                State.Done -> Success
                State.Now, State.Next -> Amber
                else -> C.text.copy(alpha = 0.25f)
            }
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = 15.dp).size(if (state == State.Now) 14.dp else 11.dp).clip(CircleShape)
                    .background(if (state == State.Done || state == State.Now) dotColor else Color.Transparent)
                    .border(2.dp, dotColor, CircleShape)
            )
        }
        // Cartão
        val shape = RoundedCornerShape(20.dp)
        Row(
            Modifier.weight(1f).padding(bottom = 10.dp).clip(shape)
                .background(if (state == State.Now) Amber.copy(alpha = 0.16f) else C.glass)
                .border(if (state == State.Now) 1.5.dp else 0.5.dp, if (state == State.Now) Amber.copy(alpha = 0.8f) else C.glassBorder, shape)
                .clickable(onClick = onClick)
                .padding(start = 12.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(tint.copy(alpha = if (muted) 0.12f else 0.22f)),
                contentAlignment = Alignment.Center
            ) { Text(r.emoji, fontSize = 21.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        r.title, color = if (muted) C.muted else C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                        textDecoration = if (state == State.Done) TextDecoration.LineThrough else null
                    )
                    when (state) {
                        State.Now -> Badge("AGORA", Amber, Color(0xFF1A1300))
                        State.Next -> Badge(inText(r.minuteOfDay - nowMin).uppercase(), C.text.copy(alpha = 0.1f), C.text)
                        else -> Unit
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val sub = buildList {
                        if (r.duration > 0) add(Reminders.durationText(r.duration))
                        add(daysLabel(r.days))
                        if (state == State.Missed) add("não marcado")
                    }.joinToString(" · ")
                    Text(sub, color = C.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (r.remind) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Default.Notifications, "Com aviso", tint = C.muted, modifier = Modifier.size(13.dp))
                        if (r.before > 0) Text(" ${r.before} min antes", color = C.muted, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
            if (canCheck) CheckCircle(state == State.Done, onCheck)
        }
    }
}

@Composable
private fun Badge(text: String, bg: Color, fg: Color) {
    Text(
        text, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

@Composable
private fun CheckCircle(checked: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (checked) Success else Color.Transparent, label = "check")
    val scale by animateFloatAsState(if (checked) 1f else 0.4f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "checkScale")
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(bg)
                .border(2.dp, if (checked) Success else C.text.copy(alpha = 0.3f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (checked) Icon(IconCheck, "Feito", tint = Color.White, modifier = Modifier.size((18 * scale).dp))
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Text(
        text, color = if (selected) Color(0xFF1A1300) else C.text, fontSize = 14.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
        modifier = Modifier.clip(shape).background(if (selected) Amber else C.text.copy(alpha = 0.07f))
            .clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 9.dp)
    )
}

@Composable
private fun EmptyRoutine(onTemplate: (Routine) -> Unit, onAi: () -> Unit) {
    Column(Modifier.widthIn(max = MaxW).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🗓️", fontSize = 44.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        Text("Monte sua rotina", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "Marque horários fixos — treinar, tomar banho, dormir — e a Lume avisa na hora certa.",
            color = C.muted, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 19.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 18.dp, start = 12.dp, end = 12.dp)
        )
        val shape = RoundedCornerShape(20.dp)
        Row(
            Modifier.fillMaxWidth().clip(shape).background(C.glass).border(1.dp, Amber.copy(alpha = 0.5f), shape)
                .clickable(onClick = onAi).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LumeOrb(36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Montar com a Lume", color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Ela pergunta sua rotina e cria os horários", color = C.muted, fontSize = 12.sp)
            }
            Text("›", color = C.muted, fontSize = 24.sp)
        }
        Spacer(Modifier.height(20.dp))
        Text("OU ESCOLHA UM MODELO", color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = if (maxWidth > 520.dp) 3 else 2
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Templates.chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { t -> TemplateCard(t, Modifier.weight(1f)) { onTemplate(t) } }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateCard(t: Routine, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.clip(shape).background(C.glass).border(0.5.dp, C.glassBorder, shape).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(tintOf(t).copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
            Text(t.emoji, fontSize = 18.sp)
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(t.title, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.time(), color = C.muted, fontSize = 12.sp)
        }
    }
}

// ---------------- Criar / editar horário ----------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RoutineSheet(initial: Routine, onDismiss: () -> Unit, onSave: (Routine) -> Unit, onDelete: () -> Unit) {
    var r by remember { mutableStateOf(initial) }
    var picking by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val editing = initial.id != 0L

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = C.card, contentColor = C.text) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (editing) "Editar horário" else "Novo horário", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.text, modifier = Modifier.weight(1f))
                RoundButton(Icons.Default.Close, "Fechar", onDismiss)
            }
            Spacer(Modifier.height(16.dp))

            // Ícone + nome
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(17.dp)).background(tintOf(r).copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                    Text(r.emoji, fontSize = 28.sp)
                }
                Spacer(Modifier.width(12.dp))
                val fieldShape = RoundedCornerShape(16.dp)
                Box(
                    Modifier.weight(1f).clip(fieldShape).background(C.text.copy(alpha = 0.06f)).border(0.5.dp, C.text.copy(alpha = 0.12f), fieldShape)
                        .padding(horizontal = 14.dp, vertical = 15.dp)
                ) {
                    if (r.title.isEmpty()) Text("Nome (ex.: Treinar)", color = C.muted, fontSize = 17.sp)
                    BasicTextField(
                        r.title, { r = r.copy(title = it.take(40)) }, singleLine = true,
                        textStyle = TextStyle(color = C.text, fontSize = 17.sp, fontWeight = FontWeight.Medium),
                        cursorBrush = SolidColor(Amber), modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Emojis.forEach { e ->
                    val sel = e == r.emoji
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (sel) Amber.copy(alpha = 0.3f) else C.text.copy(alpha = 0.05f))
                            .then(if (sel) Modifier.border(1.5.dp, Amber, RoundedCornerShape(12.dp)) else Modifier)
                            .clickable { r = r.copy(emoji = e) },
                        contentAlignment = Alignment.Center
                    ) { Text(e, fontSize = 19.sp) }
                }
            }

            Section("Horário")
            Row(verticalAlignment = Alignment.CenterVertically) {
                val shape = RoundedCornerShape(18.dp)
                Text(
                    r.time(), color = C.text, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(shape).background(Amber.copy(alpha = 0.16f)).border(1.dp, Amber.copy(alpha = 0.6f), shape)
                        .clickable { picking = true }.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text("Toque para mudar", color = C.muted, fontSize = 13.sp)
            }
            Spacer(Modifier.height(12.dp))
            Text("Duração", color = C.muted, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Sem duração", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "1 h", 90 to "1 h 30", 120 to "2 h").forEach { (m, label) ->
                    Chip(label, r.duration == m) { r = r.copy(duration = m) }
                }
                if (r.duration !in listOf(0, 15, 30, 45, 60, 90, 120)) Chip(Reminders.durationText(r.duration), true) {}
            }

            Section("Dias")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                for (i in 0..6) {
                    val on = r.days and (1 shl i) != 0
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).clip(CircleShape)
                            .background(if (on) Amber else C.text.copy(alpha = 0.06f))
                            .clickable { r = r.copy(days = r.days xor (1 shl i)) },
                        contentAlignment = Alignment.Center
                    ) { Text(DayLetters[i], color = if (on) Color(0xFF1A1300) else C.muted, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                }
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Todo dia", r.days == Routine.EVERY_DAY) { r = r.copy(days = Routine.EVERY_DAY) }
                Chip("Seg a Sex", r.days == Routine.WEEKDAYS) { r = r.copy(days = Routine.WEEKDAYS) }
                Chip("Fim de semana", r.days == Routine.WEEKEND) { r = r.copy(days = Routine.WEEKEND) }
            }

            Section("Aviso")
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.text.copy(alpha = 0.05f))
                    .clickable { r = r.copy(remind = !r.remind) }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Notifications, null, tint = if (r.remind) Amber else C.muted)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Me avisar", color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(if (r.remind) "Notificação no celular" else "Sem notificação", color = C.muted, fontSize = 12.sp)
                }
                Switch(
                    r.remind, { r = r.copy(remind = it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = Amber, checkedThumbColor = Color.White)
                )
            }
            if (r.remind) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Na hora", 5 to "5 min antes", 10 to "10 min antes", 15 to "15 min antes", 30 to "30 min antes").forEach { (m, label) ->
                        Chip(label, r.before == m) { r = r.copy(before = m) }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            val ok = r.title.isNotBlank() && r.days != 0
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (ok) Amber else C.text.copy(alpha = 0.1f))
                    .clickable(enabled = ok) { onSave(r) }.padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    when { r.title.isBlank() -> "Dê um nome ao horário"; r.days == 0 -> "Escolha pelo menos um dia"; editing -> "Salvar"; else -> "Adicionar à rotina" },
                    color = if (ok) Color(0xFF1A1300) else C.muted, fontWeight = FontWeight.SemiBold, fontSize = 16.sp
                )
            }
            if (editing) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onDelete).padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) { Text("Apagar horário", color = Warn, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
            }
        }
    }

    if (picking) TimeDialog(r.hour, r.minute, onDismiss = { picking = false }) { h, m -> r = r.copy(hour = h, minute = m); picking = false }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(22.dp))
    Text(title.uppercase(), color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
    Spacer(Modifier.height(10.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(hour: Int, minute: Int, onDismiss: () -> Unit, onPick: (Int, Int) -> Unit) {
    val state = rememberTimePickerState(hour, minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.card,
        title = { Text("Escolha o horário", color = C.text) },
        text = {
            TimePicker(
                state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = C.text.copy(alpha = 0.06f),
                    selectorColor = Amber,
                    timeSelectorSelectedContainerColor = Amber.copy(alpha = 0.3f),
                    timeSelectorUnselectedContainerColor = C.text.copy(alpha = 0.06f),
                    timeSelectorSelectedContentColor = C.text,
                    timeSelectorUnselectedContentColor = C.text,
                    clockDialSelectedContentColor = Color(0xFF1A1300),
                    clockDialUnselectedContentColor = C.text,
                )
            )
        },
        confirmButton = { TextButton(onClick = { onPick(state.hour, state.minute) }) { Text("OK", color = C.accentText, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = C.muted) } }
    )
}

/** Linha da tela inicial mostrando o próximo horário (toque abre a Rotina). */
@Composable
fun NextRoutinePill(vm: LumeViewModel, now: LocalDateTime, modifier: Modifier = Modifier) {
    val nowMin = now.hour * 60 + now.minute
    val todays = vm.routines.filter { it.on(now.dayOfWeek) }.sortedBy { it.minuteOfDay }
    val current = todays.firstOrNull { it.id !in vm.doneToday && nowMin >= it.minuteOfDay && nowMin < maxOf(it.endMinute(), it.minuteOfDay + 15) }
    val next = todays.firstOrNull { it.minuteOfDay > nowMin && it.id !in vm.doneToday }
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(C.glass).border(0.5.dp, C.glassBorder, shape)
            .clickable { vm.screen = Screen.Routine }
            .padding(start = 12.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val r = current ?: next
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background((r?.let { tintOf(it) } ?: Amber).copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) { Text(r?.emoji ?: "🗓️", fontSize = 19.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when { current != null -> "AGORA"; next != null -> "PRÓXIMO · ${inText(next.minuteOfDay - nowMin).uppercase()}"; else -> "ROTINA" },
                color = if (current != null) C.accentText else C.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp
            )
            Text(
                when {
                    r != null -> "${r.title} · ${r.time()}"
                    vm.routines.isEmpty() -> "Monte seus horários do dia"
                    else -> "Tudo certo por hoje 🌙"
                },
                color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        val done = todays.count { it.id in vm.doneToday }
        if (todays.isNotEmpty()) Text("$done/${todays.size}", color = C.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text("  ›", color = C.muted, fontSize = 20.sp)
    }
}
