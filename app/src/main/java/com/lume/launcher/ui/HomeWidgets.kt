package com.lume.launcher.ui

import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.launcher.LumeViewModel
import com.lume.launcher.Screen
import com.lume.launcher.data.Apps
import com.lume.launcher.data.HomeItem
import com.lume.launcher.data.HomeLayout
import com.lume.launcher.data.Usage
import com.lume.launcher.data.WidgetType
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private val ptBR = Locale("pt", "BR")

/** Cores de destaque que a pessoa pode escolher para a tela inicial. */
val HomeAccents = listOf(Amber, Color(0xFF3B82F6), Color(0xFF22C55E), Color(0xFFEC4899), Color(0xFF8B5CF6), Color(0xFF14B8A6), Color.White)

/** Aparência compartilhada pelos widgets: cor do texto, destaque e formato. */
class WidgetLook(val text: Color, val muted: Color, val accent: Color, val layout: HomeLayout)

val LocalWidgetLook = staticCompositionLocalOf { WidgetLook(Color.White, Color.LightGray, Amber, HomeLayout.DEFAULT) }

private val W: WidgetLook @Composable get() = LocalWidgetLook.current

fun cornerOf(l: HomeLayout): Dp = listOf(8, 24, 36)[l.corners].dp

/** Altura dos widgets de meia largura: baixo, normal, alto. */
fun halfHeight(h: Int): Dp = listOf(110, 155, 200)[h].dp

/** Fundo e borda do widget conforme o estilo escolhido; o texto fica legível em cima do papel de parede. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WidgetFrame(
    modifier: Modifier = Modifier, padding: Dp = 16.dp, bare: Boolean = false,
    onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val l = W.layout
    val shape = RoundedCornerShape(cornerOf(l))
    val onWall = rememberOnWallpaper()
    val transparent = bare || l.style == "nada" || l.style == "contorno"
    val look = if (transparent) WidgetLook(onWall, onWall.copy(alpha = 0.78f), W.accent, l) else WidgetLook(C.text, C.muted, W.accent, l)
    val bg = when {
        bare -> Modifier
        l.style == "vidro" -> Modifier.background(C.glass, shape).border(0.5.dp, C.glassBorder, shape)
        l.style == "solido" -> Modifier.background(C.card, shape)
        l.style == "contorno" -> Modifier.border(1.2.dp, onWall.copy(alpha = 0.55f), shape)
        else -> Modifier
    }
    CompositionLocalProvider(LocalWidgetLook provides look) {
        Column(
            modifier.clip(shape).then(bg)
                .then(if (onClick != null || onLongClick != null) Modifier.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick) else Modifier)
                .padding(padding),
            content = content
        )
    }
}

private fun open(ctx: android.content.Context, i: Intent) =
    runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

/** Desenha o widget certo para cada item. */
@Composable
fun HomeWidget(
    item: HomeItem, vm: LumeViewModel, now: LocalDateTime,
    onVoice: () -> Unit, onUsage: () -> Unit, onEditNote: () -> Unit, onLongClick: () -> Unit,
) {
    val ctx = LocalContext.current
    val half = item.span == 1
    // Widgets de caixa têm altura fixa (mesmo em largura inteira); relógio, nota e barras crescem com o conteúdo.
    val boxed = item.type !in setOf(WidgetType.CLOCK, WidgetType.STATUS, WidgetType.NOTE, WidgetType.FAVORITES, WidgetType.ASK, WidgetType.ROUTINE)
    val m = if (half || boxed) Modifier.fillMaxWidth().height(halfHeight(item.height)) else Modifier.fillMaxWidth()
    when (item.type) {
        WidgetType.CLOCK -> ClockWidget(item, now, m, onLongClick) { open(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
        WidgetType.STATUS -> StatusWidget(item, now, m, onLongClick)
        WidgetType.BATTERY -> BatteryWidget(item, m, onLongClick) { open(ctx, Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
        WidgetType.WIFI -> WifiWidget(m, onLongClick) {
            open(ctx, Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS))
        }
        WidgetType.SIGNAL -> SignalWidget(m, onLongClick) {
            open(ctx, Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS))
        }
        WidgetType.DATE -> DateWidget(item, now, m, onLongClick)
        WidgetType.GREETING -> GreetingCard(now, vm.firstName, m, onLongClick)
        WidgetType.SCREEN_TIME -> ScreenTimeCard(vm, m, onLongClick, onUsage)
        WidgetType.ROUTINE -> NextRoutinePill(vm, now, Modifier.fillMaxWidth())
        WidgetType.ASK -> AskBar(vm, onVoice, onLongClick)
        WidgetType.FAVORITES -> FavoritesWidget(vm, m, onLongClick)
        WidgetType.STORAGE -> StorageWidget(m, onLongClick) { open(ctx, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
        WidgetType.ALARM -> AlarmWidget(m, onLongClick) { open(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
        WidgetType.TORCH -> TorchWidget(m, onLongClick)
        WidgetType.NOTE -> NoteWidget(item, m, onLongClick, onEditNote)
        WidgetType.SPACER -> Spacer(Modifier.fillMaxWidth().height(listOf(20, 48, 96)[item.height].dp))
        WidgetType.ANDROID -> AndroidWidgetView(item.widgetId, Modifier.fillMaxWidth().height(listOf(120, 190, 280)[item.height].dp).clip(RoundedCornerShape(cornerOf(W.layout))))
    }
}

// ---------- Relógio ----------

@Composable
private fun ClockWidget(item: HomeItem, now: LocalDateTime, m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val small = item.height == 0 || item.span == 1
    WidgetFrame(m, bare = W.layout.style == "vidro" && item.span == 2, onClick = onClick, onLongClick = onLong) {
        val date = now.format(DateTimeFormatter.ofPattern(if (small) "EEE, d MMM" else "EEEE, d 'de' MMMM", ptBR))
        if (item.variant == 3) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                AnalogClock(now, if (small) 86.dp else listOf(110, 140, 180)[item.height].dp)
                if (item.span == 2) Column(Modifier.padding(start = 22.dp)) {
                    Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = W.text, fontSize = 34.sp, fontWeight = FontWeight.Light)
                    Text(now.format(DateTimeFormatter.ofPattern("EEE, d 'de' MMM", ptBR)), color = W.muted, fontSize = 15.sp, maxLines = 1)
                }
            }
            return@WidgetFrame
        }
        val pattern = if (item.variant == 2) "HH:mm:ss" else "HH:mm"
        val size = when {
            item.span == 1 -> if (item.variant == 2) 30 else 42
            else -> listOf(56, 80, 104)[item.height] - if (item.variant == 2) 18 else 0
        }
        Column(Modifier.fillMaxWidth().then(if (item.span == 1) Modifier.weight(1f) else Modifier), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                now.format(DateTimeFormatter.ofPattern(pattern)), color = W.text, fontSize = size.sp,
                fontWeight = if (item.variant == 1) FontWeight.Bold else FontWeight.Light, maxLines = 1,
            )
            Text(date, color = W.muted, fontSize = if (small) 13.sp else 16.sp, maxLines = 1)
        }
    }
}

@Composable
private fun AnalogClock(now: LocalDateTime, size: Dp) {
    val text = W.text; val accent = W.accent
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2; val c = center
        drawCircle(text.copy(alpha = 0.12f), r)
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0 - 90)
            val o = Offset(c.x + cos(a).toFloat() * r * 0.86f, c.y + sin(a).toFloat() * r * 0.86f)
            drawCircle(text.copy(alpha = if (i % 3 == 0) 0.9f else 0.4f), if (i % 3 == 0) r * 0.045f else r * 0.028f, o)
        }
        fun hand(deg: Double, len: Float, w: Float, col: Color) {
            val a = Math.toRadians(deg - 90)
            drawLine(col, c, Offset(c.x + cos(a).toFloat() * r * len, c.y + sin(a).toFloat() * r * len), strokeWidth = w, cap = StrokeCap.Round)
        }
        hand((now.hour % 12 + now.minute / 60.0) * 30, 0.5f, r * 0.08f, text)
        hand((now.minute + now.second / 60.0) * 6, 0.72f, r * 0.055f, text)
        hand(now.second * 6.0, 0.8f, r * 0.025f, accent)
        drawCircle(accent, r * 0.06f)
    }
}

// ---------- Barra de status ----------

@Composable
private fun StatusWidget(item: HomeItem, now: LocalDateTime, m: Modifier, onLong: () -> Unit) {
    val b = rememberBattery(); val w = rememberWifi(); val s = rememberSignal()
    val texts = item.variant == 1
    WidgetFrame(m, padding = 14.dp, onLongClick = onLong) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = W.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            WifiGlyph(w.level, w.connected, w.enabled, Modifier.size(22.dp))
            if (texts) Text(if (w.connected) (w.name ?: "Wi-Fi") else "Sem Wi-Fi", color = W.muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 4.dp, end = 10.dp)) else Spacer(Modifier.width(12.dp))
            SignalBars(s.level, Modifier.size(20.dp))
            if (texts) Text(if (s.airplane) "Avião" else s.operator.ifBlank { "Sem chip" }, color = W.muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 4.dp, end = 10.dp)) else Spacer(Modifier.width(12.dp))
            BatteryGlyph(b.level, b.charging, Modifier.width(30.dp).height(15.dp))
            Text("${b.level.coerceAtLeast(0)}%", color = W.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

// ---------- Bateria ----------

@Composable
private fun BatteryWidget(item: HomeItem, m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val b = rememberBattery()
    val pct by animateFloatAsState(b.level.coerceAtLeast(0) / 100f, tween(800), label = "bat")
    val color = when { b.charging -> Success; b.level in 0..15 -> Warn; else -> W.accent }
    WidgetFrame(m, onClick = onClick, onLongClick = onLong) {
        when (item.variant) {
            1 -> {
                Text("Bateria", color = W.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                BatteryGlyph(b.level, b.charging, Modifier.fillMaxWidth().height(34.dp), color)
                Text("${b.level}%" + if (b.charging) "  ⚡" else "", color = W.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            }
            2 -> {
                Text(if (b.charging) "⚡ Carregando" else "Bateria", color = if (b.charging) Success else W.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Text("${b.level}%", color = W.text, fontSize = 48.sp, fontWeight = FontWeight.Light)
            }
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val track = W.text.copy(alpha = 0.14f)
                Canvas(Modifier.fillMaxHeight(0.92f).aspectRatio(1f)) {
                    val st = size.minDimension * 0.1f
                    drawArc(track, -90f, 360f, false, style = Stroke(st, cap = StrokeCap.Round), topLeft = Offset(st / 2, st / 2), size = Size(size.width - st, size.height - st))
                    drawArc(color, -90f, 360f * pct, false, style = Stroke(st, cap = StrokeCap.Round), topLeft = Offset(st / 2, st / 2), size = Size(size.width - st, size.height - st))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${b.level}%", color = W.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (b.charging) "⚡" else "🔋", fontSize = 13.sp)
                }
            }
        }
    }
}


@Composable
fun BatteryGlyph(level: Int, charging: Boolean, modifier: Modifier, fill: Color? = null) {
    val text = W.text
    val col = fill ?: when { charging -> Success; level in 0..15 -> Warn; else -> text }
    Canvas(modifier) {
        val tip = size.width * 0.07f
        val body = Size(size.width - tip, size.height)
        val rad = CornerRadius(size.height * 0.28f)
        drawRoundRect(text.copy(alpha = 0.55f), size = body, cornerRadius = rad, style = Stroke(size.height * 0.1f))
        val inset = size.height * 0.18f
        val w = (body.width - inset * 2) * (level.coerceIn(0, 100) / 100f)
        drawRoundRect(col, topLeft = Offset(inset, inset), size = Size(w, body.height - inset * 2), cornerRadius = CornerRadius(size.height * 0.14f))
        drawRoundRect(text.copy(alpha = 0.55f), topLeft = Offset(body.width + tip * 0.15f, size.height * 0.3f), size = Size(tip * 0.85f, size.height * 0.4f), cornerRadius = CornerRadius(tip))
    }
}

// ---------- Wi-Fi e sinal ----------

@Composable
fun WifiGlyph(level: Int, connected: Boolean, enabled: Boolean, modifier: Modifier) {
    val text = W.text
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height * 0.92f)
        val maxR = minOf(size.width / 2f / 0.72f, size.height * 0.88f)
        for (i in 0 until 4) {
            val r = maxR * (i + 1) / 4f
            val on = connected && level >= i + 1 || (connected && i == 0)
            val col = if (on) text else text.copy(alpha = 0.22f)
            if (i == 0) drawCircle(col, maxR * 0.12f, c)
            else drawArc(col, 225f, 90f, false, topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(maxR * 0.11f, cap = StrokeCap.Round))
        }
        if (!enabled) drawLine(text, Offset(size.width * 0.15f, size.height * 0.1f), Offset(size.width * 0.85f, size.height * 0.9f), strokeWidth = maxR * 0.1f, cap = StrokeCap.Round)
    }
}

@Composable
fun SignalBars(level: Int, modifier: Modifier) {
    val text = W.text
    Canvas(modifier) {
        val n = 4; val gap = size.width * 0.08f
        val bw = (size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val h = size.height * (i + 1) / n
            drawRoundRect(
                if (level > i) text else text.copy(alpha = 0.22f),
                topLeft = Offset(i * (bw + gap), size.height - h), size = Size(bw, h), cornerRadius = CornerRadius(bw * 0.3f)
            )
        }
    }
}

@Composable
private fun WifiWidget(m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val w = rememberWifi()
    WidgetFrame(m, onClick = onClick, onLongClick = onLong) {
        WifiGlyph(w.level, w.connected, w.enabled, Modifier.size(40.dp))
        Spacer(Modifier.weight(1f))
        Text("Wi-Fi", color = W.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(
            when { !w.enabled -> "Desligado"; w.connected -> w.name ?: "Conectado"; else -> "Sem conexão" },
            color = if (w.connected) W.accent else W.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SignalWidget(m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val s = rememberSignal()
    WidgetFrame(m, onClick = onClick, onLongClick = onLong) {
        SignalBars(s.level, Modifier.width(40.dp).height(32.dp))
        Spacer(Modifier.weight(1f))
        Text(s.operator.ifBlank { "Celular" }, color = W.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(
            when { s.airplane -> "✈ Modo avião"; s.level < 0 -> "Sem sinal ou sem chip"; else -> listOf("Muito fraco", "Fraco", "Bom", "Ótimo", "Excelente")[s.level.coerceIn(0, 4)] },
            color = W.muted, fontSize = 13.sp, maxLines = 1
        )
    }
}

// ---------- Data, saudação, tempo de tela ----------

@Composable
private fun DateWidget(item: HomeItem, now: LocalDateTime, m: Modifier, onLong: () -> Unit) {
    WidgetFrame(m, onLongClick = onLong) {
        if (item.variant == 1) {
            Spacer(Modifier.weight(1f))
            Text(now.format(DateTimeFormatter.ofPattern("EEEE", ptBR)).replaceFirstChar { it.uppercase() }, color = W.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(now.format(DateTimeFormatter.ofPattern("d 'de' MMMM", ptBR)), color = W.muted, fontSize = 15.sp)
        } else {
            Text(now.format(DateTimeFormatter.ofPattern("MMMM", ptBR)).uppercase(), color = W.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(now.dayOfMonth.toString(), color = W.text, fontSize = 46.sp, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
            Text(now.format(DateTimeFormatter.ofPattern("EEEE", ptBR)), color = W.muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun GreetingCard(now: LocalDateTime, name: String?, m: Modifier, onLong: () -> Unit) {
    val h = now.hour
    val greet = when (h) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" }
    WidgetFrame(m, onLongClick = onLong) {
        Text(if (h !in 5..17) "🌙" else if (h < 12) "🌤️" else "☀️", fontSize = 28.sp)
        Spacer(Modifier.weight(1f))
        Text(greet, color = W.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp)
        Text(name ?: "Tenha um ótimo dia", color = W.muted, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
private fun ScreenTimeCard(vm: LumeViewModel, m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    WidgetFrame(m, onClick = onClick, onLongClick = onLong) {
        Text("Hoje", color = W.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        val s = vm.usage
        if (!vm.hasUsageAccess) {
            Spacer(Modifier.weight(1f))
            Text("Tempo de tela", color = W.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("Toque para ativar", color = W.accent, fontSize = 13.sp)
            return@WidgetFrame
        }
        Text(if (s == null) "…" else Usage.format(s.today), color = W.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        val days = s?.days ?: List(7) { 0L }
        val max = (days.maxOrNull() ?: 0L).coerceAtLeast(1L)
        Row(Modifier.fillMaxWidth().height(40.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
            days.forEachIndexed { i, d ->
                Box(Modifier.weight(1f).fillMaxHeight((d.toFloat() / max).coerceIn(0.08f, 1f)).clip(RoundedCornerShape(3.dp))
                    .background(if (i == days.lastIndex) W.accent else W.text.copy(alpha = 0.22f)))
            }
        }
    }
}

// ---------- Pergunte à Lume, favoritos ----------

@Composable
private fun AskBar(vm: LumeViewModel, onVoice: () -> Unit, onLong: () -> Unit) {
    val shape = RoundedCornerShape(cornerOf(W.layout).coerceAtLeast(14.dp))
    Row(
        Modifier.fillMaxWidth().clip(shape).background(C.glass).border(0.5.dp, C.glassBorder, shape)
            .combinedClickableCompat(onClick = { vm.newChat(); vm.screen = Screen.Chat }, onLongClick = onLong)
            .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(W.accent))
        Spacer(Modifier.width(10.dp))
        Text("Pergunte à Lume", color = C.muted, fontSize = 15.sp, modifier = Modifier.weight(1f))
        IconButton(onClick = onVoice) { Icon(MicIcon, "Falar", tint = C.text) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit, onLongClick: () -> Unit) =
    this.then(Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick))

@Composable
private fun FavoritesWidget(vm: LumeViewModel, m: Modifier, onLong: () -> Unit) {
    val ctx = LocalContext.current
    val apps = vm.favorites.mapNotNull { k -> vm.apps.firstOrNull { it.key == k } }
    WidgetFrame(m, padding = 12.dp, onLongClick = onLong) {
        if (apps.isEmpty()) {
            Text("⭐ Favoritos", color = W.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Na lista de apps, segure um app e toque em “Favoritar”.", color = W.muted, fontSize = 13.sp)
            return@WidgetFrame
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            apps.forEach { app ->
                Column(
                    Modifier.width(66.dp).clip(RoundedCornerShape(14.dp)).clickable { Apps.launch(ctx, app); vm.recordLaunch(app) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(app.icon, app.label, Modifier.size(46.dp))
                    Text(app.label, color = W.text, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

// ---------- Armazenamento, alarme, lanterna, nota ----------

@Composable
private fun StorageWidget(m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val s = rememberStorage()
    val frac by animateFloatAsState(if (s.totalGb > 0) s.usedGb / s.totalGb else 0f, tween(900), label = "st")
    WidgetFrame(m, onClick = onClick, onLongClick = onLong) {
        Text("Armazenamento", color = W.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        Text("${(frac * 100).toInt()}%", color = W.text, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(W.text.copy(alpha = 0.15f))) {
            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(if (frac > 0.9f) Warn else W.accent))
        }
        Text("%.0f de %.0f GB".format(s.usedGb, s.totalGb), color = W.muted, fontSize = 12.sp)
    }
}

@Composable
private fun AlarmWidget(m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val t = rememberNextAlarm()
    WidgetFrame(m, onClick = onClick, onLongClick = onLong) {
        Text("⏰", fontSize = 26.sp)
        Spacer(Modifier.weight(1f))
        if (t == null) {
            Text("Sem alarme", color = W.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("Toque para criar", color = W.muted, fontSize = 13.sp)
        } else {
            val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(t), ZoneId.systemDefault())
            val today = LocalDateTime.now().toLocalDate()
            val day = when (dt.toLocalDate()) { today -> "hoje"; today.plusDays(1) -> "amanhã"; else -> dt.format(DateTimeFormatter.ofPattern("EEE", ptBR)) }
            Text(dt.format(DateTimeFormatter.ofPattern("HH:mm")), color = W.text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Text("Despertador · $day", color = W.muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun TorchWidget(m: Modifier, onLong: () -> Unit) {
    val t = rememberTorch()
    val glow by animateColorAsState(if (t.on) W.accent else W.text.copy(alpha = 0.12f), spring(), label = "torch")
    WidgetFrame(m, onClick = { t.toggle?.invoke() }, onLongClick = onLong) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(glow), contentAlignment = Alignment.Center) { Text("🔦", fontSize = 24.sp) }
        Spacer(Modifier.weight(1f))
        Text("Lanterna", color = W.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(if (t.toggle == null) "Sem flash" else if (t.on) "Ligada" else "Desligada", color = if (t.on) W.accent else W.muted, fontSize = 13.sp)
    }
}

@Composable
private fun NoteWidget(item: HomeItem, m: Modifier, onLong: () -> Unit, onEdit: () -> Unit) {
    WidgetFrame(m, onClick = onEdit, onLongClick = onLong) {
        Text("📝 Nota", color = W.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            item.text.ifBlank { "Toque para escrever um lembrete" }, color = if (item.text.isBlank()) W.muted else W.text,
            fontSize = listOf(14, 17, 20)[item.height].sp, lineHeight = listOf(19, 23, 27)[item.height].sp,
            maxLines = listOf(2, 4, 7)[item.height], overflow = TextOverflow.Ellipsis
        )
    }
}
