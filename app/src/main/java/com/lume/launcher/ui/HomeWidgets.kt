package com.lume.launcher.ui

import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val ptBR = Locale("pt", "BR")
private fun fmt(p: String) = DateTimeFormatter.ofPattern(p, ptBR)

/** Cores de destaque que a pessoa pode escolher. */
val HomeAccents = listOf(
    Amber, Color(0xFF3B82F6), Color(0xFF22C55E), Color(0xFFEC4899), Color(0xFF8B5CF6),
    Color(0xFF14B8A6), Color(0xFFEF4444), Color(0xFFF97316), Color(0xFF06B6D4), Color.White,
)

/** Aparência compartilhada pelos widgets: cor do texto, destaque e formato. */
class WidgetLook(val text: Color, val muted: Color, val accent: Color, val layout: HomeLayout, val onAccent: Color = Color.White)

val LocalWidgetLook = staticCompositionLocalOf { WidgetLook(Color.White, Color.LightGray, Amber, HomeLayout.DEFAULT) }
/** O widget sendo desenhado (para o visual e a cor próprios dele). */
val LocalHomeItem = staticCompositionLocalOf<HomeItem?> { null }

private val W: WidgetLook @Composable get() = LocalWidgetLook.current
private val compact: Boolean @Composable get() = (LocalHomeItem.current?.span ?: 2) == 1

fun cornerOf(l: HomeLayout): Dp = listOf(6, 18, 28, 40)[l.corners.coerceIn(0, 3)].dp

/** Altura dos widgets de caixa: pequeno, médio, grande, enorme. */
fun boxHeight(h: Int): Dp = listOf(100, 155, 210, 270)[h.coerceIn(0, 3)].dp

private fun deep(c: Color) = lerp(c, Color(0xFF0B1026), 0.55f)

/**
 * Fundo, borda e cores do widget conforme o visual escolhido (o do widget ou o da tela).
 * Também dá o "afundar" ao tocar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WidgetFrame(
    modifier: Modifier = Modifier, padding: Dp = 16.dp, bare: Boolean = false,
    onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val l = W.layout
    val item = LocalHomeItem.current
    val skin = if (bare) "nada" else item?.skin?.ifBlank { null } ?: l.style
    val accent = item?.tint?.takeIf { it >= 0 }?.let { HomeAccents.getOrNull(it) } ?: W.accent
    val shape = RoundedCornerShape(cornerOf(l))
    val onWall = rememberOnWallpaper()
    val look = when (skin) {
        "claro" -> WidgetLook(Color(0xFF14151A), Color(0xFF5E6270), accent.let { if (it == Color.White) Color(0xFF14151A) else it }, l)
        "gradiente", "aurora", "cor" -> WidgetLook(Color.White, Color.White.copy(alpha = 0.78f), Color.White, l, onAccent = accent)
        "neon", "amoled" -> WidgetLook(Color.White, Color.White.copy(alpha = 0.66f), accent, l)
        "nada", "contorno" -> WidgetLook(onWall, onWall.copy(alpha = 0.78f), accent, l)
        else -> WidgetLook(C.text, C.muted, accent, l)
    }
    val aurora = if (skin == "aurora") {
        val t = rememberInfiniteTransition(label = "aurora")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "a")
    } else null
    val bg = when (skin) {
        "vidro" -> Modifier.background(C.glass, shape).border(0.5.dp, C.glassBorder, shape)
        "solido" -> Modifier.background(C.card, shape)
        "contorno" -> Modifier.border(1.3.dp, onWall.copy(alpha = 0.6f), shape)
        "gradiente" -> Modifier.background(Brush.linearGradient(listOf(lerp(accent, Color.White, 0.12f), accent, deep(accent))), shape)
        "neon" -> Modifier.shadow(16.dp, shape, ambientColor = accent, spotColor = accent)
            .background(Color(0xF20A0A12), shape).border(1.6.dp, Brush.linearGradient(listOf(accent, lerp(accent, Color.White, 0.5f), accent)), shape)
        "claro" -> Modifier.shadow(6.dp, shape).background(Color.White.copy(alpha = 0.95f), shape)
        "amoled" -> Modifier.background(Color.Black, shape).border(0.5.dp, Color.White.copy(alpha = 0.14f), shape)
        "cor" -> Modifier.background(accent.copy(alpha = 0.32f), shape).border(1.dp, accent.copy(alpha = 0.6f), shape)
        "aurora" -> Modifier.clip(shape).drawBehind {
            val a = (aurora?.value ?: 0f) * 2f * PI.toFloat()
            val r = size.maxDimension
            val c = Offset(size.width / 2, size.height / 2)
            drawRect(Brush.linearGradient(
                listOf(accent, Color(0xFF8B5CF6), Color(0xFF06B6D4), deep(accent)),
                start = c + Offset(cos(a) * r, sin(a) * r), end = c - Offset(cos(a) * r, sin(a) * r),
            ))
        }
        else -> Modifier
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f, stiffness = 700f), label = "press")
    CompositionLocalProvider(LocalWidgetLook provides look) {
        Column(
            modifier.graphicsLayer { scaleX = press; scaleY = press }.then(bg).clip(shape)
                .then(
                    if (onClick != null || onLongClick != null)
                        Modifier.combinedClickable(interactionSource = source, indication = null, onClick = { onClick?.invoke() }, onLongClick = onLongClick)
                    else Modifier
                )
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
    val fixed = Modifier.fillMaxWidth().height(boxHeight(item.height))
    val v = item.variant.coerceIn(0, (item.type.variants.size - 1).coerceAtLeast(0))
    CompositionLocalProvider(LocalHomeItem provides item) {
        when (item.type) {
            WidgetType.CLOCK -> ClockWidget(item, v, now, if (item.span <= 2) fixed else Modifier.fillMaxWidth(), onLongClick) { open(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            WidgetType.STATUS -> StatusWidget(v, now, Modifier.fillMaxWidth(), onLongClick)
            WidgetType.BATTERY -> BatteryWidget(v, fixed, onLongClick) { open(ctx, Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
            WidgetType.WIFI -> WifiWidget(v, fixed, onLongClick) {
                open(ctx, Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS))
            }
            WidgetType.SIGNAL -> SignalWidget(v, fixed, onLongClick) {
                open(ctx, Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS))
            }
            WidgetType.DATE -> DateWidget(v, now, fixed, onLongClick) { open(ctx, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)) }
            WidgetType.GREETING -> GreetingCard(v, now, vm.firstName, fixed, onLongClick)
            WidgetType.SCREEN_TIME -> ScreenTimeCard(v, vm, fixed, onLongClick, onUsage)
            WidgetType.ROUTINE -> NextRoutinePill(vm, now, Modifier.fillMaxWidth())
            WidgetType.ASK -> AskBar(vm, onVoice, onLongClick)
            WidgetType.FAVORITES -> FavoritesWidget(v, vm, onLongClick)
            WidgetType.STORAGE -> StorageWidget(v, fixed, onLongClick) { open(ctx, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
            WidgetType.ALARM -> AlarmWidget(fixed, onLongClick) { open(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            WidgetType.TORCH -> TorchWidget(v, fixed, onLongClick)
            WidgetType.NOTE -> NoteWidget(item, v, fixed, onLongClick, onEditNote)
            WidgetType.SPACER -> Box(
                Modifier.fillMaxWidth().height(listOf(24, 64, 120, 180)[item.height.coerceIn(0, 3)].dp)
                    .then(if (vm.editingHome) Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f)) else Modifier),
                contentAlignment = Alignment.Center
            ) { if (vm.editingHome) Text("espaço", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp) }
            WidgetType.ANDROID -> AndroidWidgetView(item.widgetId, Modifier.fillMaxWidth().height(listOf(120, 190, 280, 360)[item.height.coerceIn(0, 3)].dp).clip(RoundedCornerShape(cornerOf(W.layout))))
        }
    }
}

@Composable
private fun Centered(content: @Composable BoxScope.() -> Unit) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)

// ---------- Relógio ----------

@Composable
private fun ClockWidget(item: HomeItem, v: Int, now: LocalDateTime, m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val small = item.span <= 2
    val bareClock = item.span >= 3 && item.skin.isBlank() && W.layout.style == "vidro"
    WidgetFrame(m, bare = bareClock, onClick = onClick, onLongClick = onLong) {
        val hm = now.format(fmt("HH:mm"))
        val date = now.format(fmt(if (small) "EEE, d MMM" else "EEEE, d 'de' MMMM"))
        if (compact) {
            Centered {
                if (v == 3) AnalogClock(now, 72.dp)
                else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(now.format(fmt("HH")), color = W.text, fontSize = 30.sp, fontWeight = if (v == 1) FontWeight.Bold else FontWeight.Light, lineHeight = 32.sp)
                    Text(now.format(fmt("mm")), color = W.accent, fontSize = 30.sp, fontWeight = if (v == 1) FontWeight.Bold else FontWeight.Light, lineHeight = 32.sp)
                }
            }
            return@WidgetFrame
        }
        val scale = listOf(0.7f, 1f, 1.3f, 1.6f)[item.height.coerceIn(0, 3)]
        when (v) {
            3 -> Row(Modifier.fillMaxWidth().then(if (small) Modifier.fillMaxHeight() else Modifier), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                AnalogClock(now, if (small) 96.dp else (120 * scale).dp)
                if (!small) Column(Modifier.padding(start = 22.dp)) {
                    Text(hm, color = W.text, fontSize = 34.sp, fontWeight = FontWeight.Light)
                    Text(now.format(fmt("EEE, d 'de' MMM")), color = W.muted, fontSize = 15.sp, maxLines = 1)
                }
            }
            4 -> Column(Modifier.fillMaxWidth().then(if (small) Modifier.fillMaxHeight() else Modifier), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val fs = if (small) 46 else (70 * scale).toInt()
                Text(now.format(fmt("HH")), color = W.text, fontSize = fs.sp, fontWeight = FontWeight.Bold, lineHeight = (fs * 0.95).sp)
                Text(now.format(fmt("mm")), color = W.accent, fontSize = fs.sp, fontWeight = FontWeight.Bold, lineHeight = (fs * 0.95).sp)
                if (!small) Text(date, color = W.muted, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
            }
            5 -> Column(Modifier.fillMaxWidth().then(if (small) Modifier.fillMaxHeight() else Modifier), verticalArrangement = Arrangement.Bottom) {
                Text(now.format(fmt("EEEE")).replaceFirstChar { it.uppercase() }, color = W.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(hm, color = W.text, fontSize = (if (small) 40 else (52 * scale).toInt()).sp, fontWeight = FontWeight.Medium)
                Text(now.format(fmt("d 'de' MMMM")), color = W.muted, fontSize = 14.sp, maxLines = 1)
            }
            else -> Column(Modifier.fillMaxWidth().then(if (small) Modifier.fillMaxHeight() else Modifier), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val base = if (small) 44 else (80 * scale).toInt()
                Text(
                    now.format(fmt(if (v == 2) "HH:mm:ss" else "HH:mm")), color = W.text,
                    fontSize = (if (v == 2) base * 0.72f else base.toFloat()).sp,
                    fontWeight = if (v == 1) FontWeight.Bold else FontWeight.Light, maxLines = 1,
                )
                Text(date, color = W.muted, fontSize = if (small) 13.sp else 16.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun AnalogClock(now: LocalDateTime, size: Dp) {
    val text = W.text; val accent = W.accent
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2; val c = center
        drawCircle(text.copy(alpha = 0.1f), r)
        drawCircle(text.copy(alpha = 0.25f), r, style = Stroke(r * 0.02f))
        for (i in 0 until 60) {
            val a = Math.toRadians(i * 6.0 - 90)
            val big = i % 5 == 0
            val o1 = Offset(c.x + cos(a).toFloat() * r * (if (big) 0.8f else 0.86f), c.y + sin(a).toFloat() * r * (if (big) 0.8f else 0.86f))
            val o2 = Offset(c.x + cos(a).toFloat() * r * 0.92f, c.y + sin(a).toFloat() * r * 0.92f)
            drawLine(text.copy(alpha = if (big) 0.9f else 0.3f), o1, o2, strokeWidth = if (big) r * 0.035f else r * 0.015f, cap = StrokeCap.Round)
        }
        fun hand(deg: Double, len: Float, w: Float, col: Color) {
            val a = Math.toRadians(deg - 90)
            drawLine(col, c, Offset(c.x + cos(a).toFloat() * r * len, c.y + sin(a).toFloat() * r * len), strokeWidth = w, cap = StrokeCap.Round)
        }
        hand((now.hour % 12 + now.minute / 60.0) * 30, 0.5f, r * 0.08f, text)
        hand((now.minute + now.second / 60.0) * 6, 0.72f, r * 0.05f, text)
        hand(now.second * 6.0, 0.8f, r * 0.022f, accent)
        drawCircle(accent, r * 0.06f)
    }
}

// ---------- Barra de status ----------

@Composable
private fun StatusWidget(v: Int, now: LocalDateTime, m: Modifier, onLong: () -> Unit) {
    val b = rememberBattery(); val w = rememberWifi(); val s = rememberSignal()
    WidgetFrame(m, padding = if (v == 2) 10.dp else 14.dp, onLongClick = onLong) {
        if (v == 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip(Modifier.weight(1f)) { Text(now.format(fmt("HH:mm")), color = W.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                Chip(Modifier.weight(1f)) { WifiGlyph(w.level, w.connected, w.enabled, Modifier.size(18.dp)) }
                Chip(Modifier.weight(1f)) { SignalBars(s.level, Modifier.size(16.dp)) }
                Chip(Modifier.weight(1.3f)) {
                    BatteryGlyph(b.level, b.charging, Modifier.width(22.dp).height(11.dp))
                    Text(" ${b.level.coerceAtLeast(0)}%", color = W.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
            return@WidgetFrame
        }
        val texts = v == 1
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(now.format(fmt("HH:mm")), color = W.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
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

@Composable
private fun Chip(m: Modifier, content: @Composable () -> Unit) {
    Row(
        m.height(38.dp).clip(RoundedCornerShape(50)).background(W.text.copy(alpha = 0.1f)),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

// ---------- Bateria ----------

@Composable
private fun BatteryWidget(v: Int, m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val b = rememberBattery()
    val pct by animateFloatAsState(b.level.coerceAtLeast(0) / 100f, tween(900), label = "bat")
    val color = when { b.charging -> Success; b.level in 0..15 -> Warn; else -> W.accent }
    val variant = if (compact && v != 3) 0 else v
    WidgetFrame(m, padding = if (variant == 3) 0.dp else 16.dp, onClick = onClick, onLongClick = onLong) {
        when (variant) {
            1 -> {
                Text(if (b.charging) "⚡ Carregando" else "Bateria", color = if (b.charging) Success else W.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                BatteryGlyph(b.level, b.charging, Modifier.fillMaxWidth().height(34.dp), color)
                Text("${b.level}%", color = W.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            }
            2 -> {
                Text(if (b.charging) "⚡ Carregando" else "🔋 Bateria", color = if (b.charging) Success else W.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${b.level}", color = W.text, fontSize = 54.sp, fontWeight = FontWeight.Light, lineHeight = 56.sp)
                    Text("%", color = W.accent, fontSize = 22.sp, modifier = Modifier.padding(bottom = 8.dp, start = 2.dp))
                }
            }
            3 -> LiquidBattery(pct, b.level, b.charging, color)
            4 -> {
                Text(if (b.charging) "⚡ Carregando" else "Bateria", color = if (b.charging) Success else W.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                val on = (b.level + 5) / 10
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (row in 0 until 2) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (i in 0 until 5) {
                            val idx = row * 5 + i
                            Box(Modifier.size(14.dp).clip(CircleShape).background(if (idx < on) color else W.text.copy(alpha = 0.15f)))
                        }
                    }
                }
                Text("${b.level}%", color = W.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            }
            else -> Centered {
                val track = W.text.copy(alpha = 0.14f)
                Canvas(Modifier.fillMaxHeight(0.92f).aspectRatio(1f)) {
                    val st = size.minDimension * 0.1f
                    val tl = Offset(st / 2, st / 2); val sz = Size(size.width - st, size.height - st)
                    drawArc(track, -90f, 360f, false, style = Stroke(st, cap = StrokeCap.Round), topLeft = tl, size = sz)
                    drawArc(Brush.sweepGradient(listOf(color.copy(alpha = 0.6f), color, color.copy(alpha = 0.6f))), -90f, 360f * pct, false, style = Stroke(st, cap = StrokeCap.Round), topLeft = tl, size = sz)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${b.level}%", color = W.text, fontSize = if (compact) 15.sp else 22.sp, fontWeight = FontWeight.SemiBold)
                    if (!compact) Text(if (b.charging) "⚡" else "🔋", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun LiquidBattery(pct: Float, level: Int, charging: Boolean, color: Color) {
    val t = rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(0f, 2f * PI.toFloat(), infiniteRepeatable(tween(if (charging) 1800 else 4200, easing = LinearEasing)), label = "ph")
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.matchParentSize()) {
            val top = size.height * (1f - pct)
            val amp = size.height * 0.025f
            fun wave(shift: Float, alpha: Float) {
                val p = Path().apply {
                    moveTo(0f, top)
                    var x = 0f
                    while (x <= size.width) {
                        lineTo(x, top + sin(x / size.width * 2f * PI.toFloat() * 1.3f + phase + shift) * amp); x += 6f
                    }
                    lineTo(size.width, size.height); lineTo(0f, size.height); close()
                }
                drawPath(p, Brush.verticalGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * 0.55f)), startY = top, endY = size.height))
            }
            wave(1.6f, 0.35f); wave(0f, 0.85f)
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$level%", color = W.text, fontSize = if (compact) 18.sp else 32.sp, fontWeight = FontWeight.Bold)
            if (!compact) Text(if (charging) "⚡ carregando" else "bateria", color = W.text.copy(alpha = 0.8f), fontSize = 12.sp)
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
fun WifiGlyph(level: Int, connected: Boolean, enabled: Boolean, modifier: Modifier, on: Color? = null) {
    val text = on ?: W.text
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height * 0.92f)
        val maxR = minOf(size.width / 2f / 0.72f, size.height * 0.88f)
        for (i in 0 until 4) {
            val r = maxR * (i + 1) / 4f
            val lit = connected && (level >= i + 1 || i == 0)
            val col = if (lit) text else text.copy(alpha = 0.22f)
            if (i == 0) drawCircle(col, maxR * 0.12f, c)
            else drawArc(col, 225f, 90f, false, topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(maxR * 0.11f, cap = StrokeCap.Round))
        }
        if (!enabled) drawLine(text, Offset(size.width * 0.15f, size.height * 0.1f), Offset(size.width * 0.85f, size.height * 0.9f), strokeWidth = maxR * 0.1f, cap = StrokeCap.Round)
    }
}

@Composable
fun SignalBars(level: Int, modifier: Modifier, on: Color? = null) {
    val text = on ?: W.text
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

private val levelNames = listOf("Muito fraco", "Fraco", "Bom", "Ótimo", "Excelente")

@Composable
private fun WifiWidget(v: Int, m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val w = rememberWifi()
    val status = when { !w.enabled -> "Desligado"; w.connected -> w.name ?: "Conectado"; else -> "Sem conexão" }
    WidgetFrame(m, onClick = onClick, onLongClick = onLong) {
        when {
            compact -> Centered { WifiGlyph(w.level, w.connected, w.enabled, Modifier.size(40.dp), if (w.connected) W.accent else null) }
            v == 1 -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                WifiGlyph(w.level, w.connected, w.enabled, Modifier.size(54.dp), if (w.connected) W.accent else null)
                Text(status, color = W.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
            }
            v == 2 -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WifiGlyph(w.level, w.connected, w.enabled, Modifier.size(26.dp))
                    Text("  Wi-Fi", color = W.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.weight(1f))
                Text(status, color = W.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (i in 0 until 4) Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (w.connected && w.level > i) W.accent else W.text.copy(alpha = 0.15f)))
                }
                Text(if (w.connected) "Sinal " + levelNames[w.level.coerceIn(0, 4)].lowercase() else "—", color = W.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
            else -> {
                WifiGlyph(w.level, w.connected, w.enabled, Modifier.size(40.dp))
                Spacer(Modifier.weight(1f))
                Text("Wi-Fi", color = W.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(status, color = if (w.connected) W.accent else W.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SignalWidget(v: Int, m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val s = rememberSignal()
    val quality = when { s.airplane -> "✈ Modo avião"; s.level < 0 -> "Sem sinal ou sem chip"; else -> levelNames[s.level.coerceIn(0, 4)] }
    WidgetFrame(m, onClick = onClick, onLongClick = onLong) {
        when {
            compact -> Centered { SignalBars(s.level, Modifier.width(36.dp).height(30.dp)) }
            v == 1 -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                SignalBars(s.level, Modifier.width(52.dp).height(42.dp), W.accent)
                Text(s.operator.ifBlank { "Celular" }, color = W.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 10.dp))
                Text(quality, color = W.muted, fontSize = 12.sp, maxLines = 1)
            }
            else -> {
                SignalBars(s.level, Modifier.width(40.dp).height(32.dp))
                Spacer(Modifier.weight(1f))
                Text(s.operator.ifBlank { "Celular" }, color = W.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(quality, color = W.muted, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

// ---------- Data ----------

@Composable
private fun DateWidget(v: Int, now: LocalDateTime, m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    WidgetFrame(m, padding = if (v == 3 && !compact) 0.dp else if (v == 2) 12.dp else 16.dp, onClick = onClick, onLongClick = onLong) {
        if (compact) {
            Centered {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(now.format(fmt("EEE")).uppercase().trimEnd('.'), color = W.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(now.dayOfMonth.toString(), color = W.text, fontSize = 32.sp, fontWeight = FontWeight.Light)
                }
            }
            return@WidgetFrame
        }
        when (v) {
            1 -> {
                Spacer(Modifier.weight(1f))
                Text(now.format(fmt("EEEE")).replaceFirstChar { it.uppercase() }, color = W.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(now.format(fmt("d 'de' MMMM")), color = W.muted, fontSize = 15.sp)
            }
            2 -> MonthGrid(now)
            3 -> {
                Box(Modifier.fillMaxWidth().height(34.dp).background(W.accent), contentAlignment = Alignment.Center) {
                    Text(now.format(fmt("MMMM")).uppercase(), color = if (W.accent == Color.White) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                }
                Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(now.dayOfMonth.toString(), color = W.text, fontSize = 48.sp, fontWeight = FontWeight.Bold, lineHeight = 50.sp)
                    Text(now.format(fmt("EEEE")), color = W.muted, fontSize = 14.sp)
                }
            }
            else -> {
                Text(now.format(fmt("MMMM")).uppercase(), color = W.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(now.dayOfMonth.toString(), color = W.text, fontSize = 46.sp, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
                Text(now.format(fmt("EEEE")), color = W.muted, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun ColumnScope.MonthGrid(now: LocalDateTime) {
    val first = now.toLocalDate().withDayOfMonth(1)
    val offset = first.dayOfWeek.value % 7
    val days = first.lengthOfMonth()
    val weeks = (offset + days + 6) / 7
    Text(now.format(fmt("MMMM")).replaceFirstChar { it.uppercase() }, color = W.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
    Row(Modifier.fillMaxWidth()) {
        listOf("D", "S", "T", "Q", "Q", "S", "S").forEach { Text(it, color = W.muted, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
    }
    for (w in 0 until weeks) Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
        for (d in 0 until 7) {
            val n = w * 7 + d - offset + 1
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                if (n in 1..days) {
                    val today = n == now.dayOfMonth
                    Box(
                        Modifier.size(20.dp).clip(CircleShape).background(if (today) W.accent else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) { Text("$n", color = if (today) W.onAccent.let { if (it == W.accent) Color.Black else it } else W.text, fontSize = 10.sp, fontWeight = if (today) FontWeight.Bold else FontWeight.Normal) }
                }
            }
        }
    }
}

// ---------- Saudação, tempo de tela ----------

@Composable
private fun GreetingCard(v: Int, now: LocalDateTime, name: String?, m: Modifier, onLong: () -> Unit) {
    val h = now.hour
    val greet = when (h) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" }
    val icon = if (h !in 5..17) "🌙" else if (h < 12) "🌤️" else "☀️"
    if (v == 1) {
        val sky = when (h) {
            in 5..7 -> listOf(Color(0xFFFFB37A), Color(0xFFE76F9A), Color(0xFF6D5BD0))
            in 8..15 -> listOf(Color(0xFF7CC8FF), Color(0xFF3B82F6), Color(0xFF1E40AF))
            in 16..18 -> listOf(Color(0xFFFFC26B), Color(0xFFF2709C), Color(0xFF7B4397))
            else -> listOf(Color(0xFF0F172A), Color(0xFF1E1B4B), Color(0xFF312E81))
        }
        WidgetFrame(m, padding = 0.dp, bare = true, onLongClick = onLong) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(sky))) {
                if (h !in 6..18) Canvas(Modifier.matchParentSize()) {
                    val seeds = listOf(0.1f to 0.2f, 0.3f to 0.1f, 0.55f to 0.25f, 0.8f to 0.12f, 0.7f to 0.4f, 0.2f to 0.45f, 0.9f to 0.3f)
                    seeds.forEach { (x, y) -> drawCircle(Color.White.copy(alpha = 0.8f), 2.2f, Offset(size.width * x, size.height * y)) }
                }
                Column(Modifier.padding(16.dp).fillMaxSize()) {
                    Text(icon, fontSize = if (compact) 22.sp else 30.sp)
                    Spacer(Modifier.weight(1f))
                    if (!compact) {
                        Text(greet, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(name ?: "Tenha um ótimo dia", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 1)
                    }
                }
            }
        }
        return
    }
    WidgetFrame(m, onLongClick = onLong) {
        if (compact) { Centered { Text(icon, fontSize = 30.sp) }; return@WidgetFrame }
        Text(icon, fontSize = 28.sp)
        Spacer(Modifier.weight(1f))
        Text(greet, color = W.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp)
        Text(name ?: "Tenha um ótimo dia", color = W.muted, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
private fun ScreenTimeCard(v: Int, vm: LumeViewModel, m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    WidgetFrame(m, onClick = onClick, onLongClick = onLong) {
        val s = vm.usage
        if (!vm.hasUsageAccess) {
            Text("⏳", fontSize = 22.sp)
            Spacer(Modifier.weight(1f))
            if (!compact) Text("Tempo de tela", color = W.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(if (compact) "Ativar" else "Toque para ativar", color = W.accent, fontSize = 13.sp)
            return@WidgetFrame
        }
        val today = if (s == null) "…" else Usage.format(s.today)
        if (compact || v == 1) {
            Text("Hoje", color = W.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(today, color = W.text, fontSize = if (compact) 16.sp else 34.sp, fontWeight = FontWeight.SemiBold)
            if (!compact) Text("de tela", color = W.muted, fontSize = 13.sp)
            return@WidgetFrame
        }
        Text("Hoje", color = W.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(today, color = W.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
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
    WidgetFrame(
        Modifier.fillMaxWidth(), padding = 0.dp,
        onClick = { vm.newChat(); vm.screen = Screen.Chat }, onLongClick = onLong,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(W.accent))
            Spacer(Modifier.width(10.dp))
            Text("Pergunte à Lume", color = W.muted, fontSize = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onVoice), contentAlignment = Alignment.Center) {
                Icon(MicIcon, "Falar", tint = W.text)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FavoritesWidget(v: Int, vm: LumeViewModel, onLong: () -> Unit) {
    val ctx = LocalContext.current
    val apps = vm.favorites.mapNotNull { k -> vm.apps.firstOrNull { it.key == k } }
    WidgetFrame(Modifier.fillMaxWidth(), padding = 12.dp, onLongClick = onLong) {
        if (apps.isEmpty()) {
            Text("⭐ Favoritos", color = W.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Na lista de apps, segure um app e toque em “Favoritar”.", color = W.muted, fontSize = 13.sp)
            return@WidgetFrame
        }
        fun launch(a: com.lume.launcher.data.AppEntry) { Apps.launch(ctx, a); vm.recordLaunch(a) }
        when (v) {
            1 -> FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                apps.forEach { app -> AppIcon(app, 48.dp, true) { launch(app) } }
            }
            2 -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceEvenly) {
                apps.forEach { app -> AppIcon(app, 54.dp, false) { launch(app) } }
            }
            else -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                apps.forEach { app -> AppIcon(app, 46.dp, true) { launch(app) } }
            }
        }
    }
}

@Composable
private fun AppIcon(app: com.lume.launcher.data.AppEntry, size: Dp, label: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(size + 20.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(app.icon, app.label, Modifier.size(size))
        if (label) Text(app.label, color = W.text, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

// ---------- Armazenamento, alarme, lanterna, nota ----------

@Composable
private fun StorageWidget(v: Int, m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val s = rememberStorage()
    val frac by animateFloatAsState(if (s.totalGb > 0) s.usedGb / s.totalGb else 0f, tween(900), label = "st")
    val col = if (frac > 0.9f) Warn else W.accent
    WidgetFrame(m, onClick = onClick, onLongClick = onLong) {
        if (compact || v == 1) {
            Centered {
                val track = W.text.copy(alpha = 0.14f)
                Canvas(Modifier.fillMaxHeight(if (compact) 0.8f else 0.85f).aspectRatio(1f)) {
                    val st = size.minDimension * 0.11f
                    val tl = Offset(st / 2, st / 2); val sz = Size(size.width - st, size.height - st)
                    drawArc(track, 135f, 270f, false, style = Stroke(st, cap = StrokeCap.Round), topLeft = tl, size = sz)
                    drawArc(col, 135f, 270f * frac, false, style = Stroke(st, cap = StrokeCap.Round), topLeft = tl, size = sz)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${(frac * 100).roundToInt()}%", color = W.text, fontSize = if (compact) 14.sp else 22.sp, fontWeight = FontWeight.SemiBold)
                    if (!compact) Text("%.0f/%.0f GB".format(s.usedGb, s.totalGb), color = W.muted, fontSize = 11.sp)
                }
            }
            return@WidgetFrame
        }
        Text("Armazenamento", color = W.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        Text("${(frac * 100).roundToInt()}%", color = W.text, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(W.text.copy(alpha = 0.15f))) {
            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(col))
        }
        Text("%.0f de %.0f GB".format(s.usedGb, s.totalGb), color = W.muted, fontSize = 12.sp)
    }
}

@Composable
private fun AlarmWidget(m: Modifier, onLong: () -> Unit, onClick: () -> Unit) {
    val t = rememberNextAlarm()
    WidgetFrame(m, onClick = onClick, onLongClick = onLong) {
        val dt = t?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) }
        if (compact) {
            Centered {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("⏰", fontSize = 20.sp)
                    Text(dt?.format(fmt("HH:mm")) ?: "—", color = W.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            return@WidgetFrame
        }
        Text("⏰", fontSize = 26.sp)
        Spacer(Modifier.weight(1f))
        if (dt == null) {
            Text("Sem alarme", color = W.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("Toque para criar", color = W.muted, fontSize = 13.sp)
        } else {
            val today = LocalDateTime.now().toLocalDate()
            val day = when (dt.toLocalDate()) { today -> "hoje"; today.plusDays(1) -> "amanhã"; else -> dt.format(fmt("EEE")) }
            Text(dt.format(fmt("HH:mm")), color = W.text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Text("Despertador · $day", color = W.muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun TorchWidget(v: Int, m: Modifier, onLong: () -> Unit) {
    val t = rememberTorch()
    val glow by animateColorAsState(if (t.on) W.accent else W.text.copy(alpha = 0.12f), spring(), label = "torch")
    val pop by animateFloatAsState(if (t.on) 1.08f else 1f, spring(dampingRatio = 0.4f), label = "pop")
    WidgetFrame(m, onClick = { t.toggle?.invoke() }, onLongClick = onLong) {
        if (compact || v == 1) {
            Centered {
                Box(
                    Modifier.fillMaxHeight(if (compact) 0.75f else 0.8f).aspectRatio(1f).graphicsLayer { scaleX = pop; scaleY = pop }
                        .then(if (t.on) Modifier.shadow(18.dp, CircleShape, ambientColor = W.accent, spotColor = W.accent) else Modifier)
                        .clip(CircleShape).background(glow),
                    contentAlignment = Alignment.Center
                ) { Text("🔦", fontSize = if (compact) 22.sp else 34.sp) }
            }
            return@WidgetFrame
        }
        Box(Modifier.size(52.dp).graphicsLayer { scaleX = pop; scaleY = pop }.clip(CircleShape).background(glow), contentAlignment = Alignment.Center) { Text("🔦", fontSize = 24.sp) }
        Spacer(Modifier.weight(1f))
        Text("Lanterna", color = W.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(if (t.toggle == null) "Sem flash" else if (t.on) "Ligada" else "Desligada", color = if (t.on) W.accent else W.muted, fontSize = 13.sp)
    }
}

@Composable
private fun NoteWidget(item: HomeItem, v: Int, m: Modifier, onLong: () -> Unit, onEdit: () -> Unit) {
    val lines = listOf(2, 4, 7, 10)[item.height.coerceIn(0, 3)]
    if (v == 1) {
        val paper = Color(0xFFFFE58A)
        WidgetFrame(m, padding = 0.dp, bare = true, onClick = onEdit, onLongClick = onLong) {
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(paper, Color(0xFFFFD45C)))).padding(16.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(46.dp).height(10.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.55f)))
                Spacer(Modifier.height(8.dp))
                Text(
                    item.text.ifBlank { "Toque para escrever um lembrete" }, color = if (item.text.isBlank()) Color(0x99503C00) else Color(0xFF3A2C00),
                    fontSize = 17.sp, lineHeight = 23.sp, maxLines = lines, overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }
    WidgetFrame(m, onClick = onEdit, onLongClick = onLong) {
        Text("📝 Nota", color = W.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            item.text.ifBlank { "Toque para escrever um lembrete" }, color = if (item.text.isBlank()) W.muted else W.text,
            fontSize = 17.sp, lineHeight = 23.sp, maxLines = lines, overflow = TextOverflow.Ellipsis
        )
    }
}
