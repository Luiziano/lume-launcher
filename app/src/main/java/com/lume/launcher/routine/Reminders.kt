package com.lume.launcher.routine

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.lume.launcher.MainActivity
import com.lume.launcher.R
import com.lume.launcher.data.Db
import com.lume.launcher.data.Prefs
import com.lume.launcher.data.Routine
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Lembretes da rotina: um único alarme agendado para o próximo aviso.
 * Quando ele toca, mostra a notificação e agenda o seguinte.
 */
object Reminders {
    private const val CHANNEL = "rotina"
    const val ACTION_FIRE = "com.lume.launcher.ROUTINE_FIRE"
    const val ACTION_DONE = "com.lume.launcher.ROUTINE_DONE"
    const val EXTRA_AT = "at"
    const val EXTRA_ID = "id"
    const val EXTRA_OPEN = "lume_open"

    /** A tela avisa aqui para recarregar quando algo muda por fora (botão "Feito" da notificação). */
    @Volatile var onChanged: (() -> Unit)? = null

    fun user(ctx: Context) = Prefs(ctx).accountEmail ?: "local"
    fun today(): String = LocalDate.now().toString()

    /** Quando o aviso deste horário toca de novo (já descontando o "avisar antes"). */
    fun nextFire(r: Routine, after: LocalDateTime): LocalDateTime? {
        if (!r.remind || r.days == 0) return null
        for (d in 0L..8L) {
            val date = after.toLocalDate().plusDays(d)
            if (!r.on(date.dayOfWeek)) continue
            val t = date.atTime(r.hour, r.minute).minusMinutes(r.before.toLong())
            if (t.isAfter(after)) return t
        }
        return null
    }

    private fun firePi(ctx: Context, at: Long = 0L) = PendingIntent.getBroadcast(
        ctx, 0,
        Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_AT, at),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** Reagenda o próximo aviso. Chamar sempre que a rotina mudar. */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(firePi(ctx))
        val now = LocalDateTime.now()
        val next = Db.get(ctx).routines(user(ctx)).mapNotNull { nextFire(it, now) }.minOrNull() ?: return
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = firePi(ctx, at)
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        runCatching {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }.onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    /** O alarme tocou: avisa de tudo que venceu entre o horário marcado e agora (o celular pode atrasar um pouco). */
    fun fire(ctx: Context, plannedAt: Long) {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now()
        val from = if (plannedAt > 0) LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(plannedAt), zone).minusSeconds(30)
            else now.minusMinutes(2)
        // Muito atrasado (celular desligado, por exemplo): não avisa coisa velha.
        if (from.isAfter(now.minusHours(1))) {
            val db = Db.get(ctx)
            val done = db.doneOn(today())
            db.routines(user(ctx))
                .filter { r -> nextFire(r, from.minusSeconds(1))?.let { !it.isAfter(now) } == true }
                .filter { it.id !in done }
                .forEach { notify(ctx, it) }
        }
        schedule(ctx)
    }

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Rotina", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Avisos dos seus horários (treinar, banho, dormir…)" }
            )
        }
    }

    fun notify(ctx: Context, r: Routine) {
        ensureChannel(ctx)
        val time = "%02d:%02d".format(r.hour, r.minute)
        val text = if (r.before > 0) "Começa em ${r.before} min, às $time" else
            "Está na hora! " + if (r.duration > 0) "($time · ${durationText(r.duration)})" else "($time)"
        val open = PendingIntent.getActivity(
            ctx, r.id.toInt(),
            Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN, "rotina").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val done = PendingIntent.getBroadcast(
            ctx, r.id.toInt(),
            Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_DONE).putExtra(EXTRA_ID, r.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(0xFFFFB020.toInt())
            .setContentTitle("${r.emoji} ${r.title}")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Feito ✓", done)
            .build()
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(r.id.toInt(), n) }
    }

    fun durationText(min: Int) = when {
        min < 60 -> "$min min"
        min % 60 == 0 -> "${min / 60} h"
        else -> "${min / 60} h ${min % 60}"
    }
}

/** Recebe o alarme, o botão "Feito" e o celular ligando (para reagendar). */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                when (intent.action) {
                    Reminders.ACTION_FIRE -> Reminders.fire(ctx, intent.getLongExtra(Reminders.EXTRA_AT, 0L))
                    Reminders.ACTION_DONE -> {
                        val id = intent.getLongExtra(Reminders.EXTRA_ID, 0L)
                        Db.get(ctx).setDone(id, Reminders.today(), true)
                        ctx.getSystemService(NotificationManager::class.java).cancel(id.toInt())
                        Reminders.onChanged?.let { cb -> android.os.Handler(android.os.Looper.getMainLooper()).post(cb) }
                    }
                    else -> Reminders.schedule(ctx) // ligou o celular, mudou a hora, atualizou o app
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
