package com.lume.launcher.agent

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import com.lume.launcher.data.AppEntry
import org.json.JSONObject
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * O "agente" da Lume: a IA pede uma ação escrevendo [[acao: {json}]] na resposta,
 * e aqui ela vira algo de verdade no celular (alarme, timer, abrir app, papel de parede…).
 */
object Actions {

    /** Lista que vai para a IA: o que ela pode fazer e com quais campos. */
    val CATALOG = """
        {"tipo":"alarme","hora":7,"minuto":30,"rotulo":"Academia","dias":["seg","qua"]}   (dias é opcional; sem dias = só uma vez)
        {"tipo":"timer","segundos":600,"rotulo":"Miojo"}
        {"tipo":"ver_alarmes"}
        {"tipo":"abrir_app","nome":"WhatsApp"}
        {"tipo":"lanterna","ligar":true}
        {"tipo":"volume","nivel":50,"canal":"midia"}   (canal: midia, toque ou alarme; nivel de 0 a 100)
        {"tipo":"papel_de_parede","tema":"aurora","onde":"ambos"}   (onde: inicio, bloqueio ou ambos; temas simples: ${Wallpapers.names()}; ou um id da biblioteca)
        {"tipo":"evento","titulo":"Dentista","inicio":"2026-12-10T14:00","fim":"2026-12-10T15:00","local":""}
        {"tipo":"mensagem","app":"whatsapp","contato":"Mãe","texto":"Vou chegar às 20h"}   (no WhatsApp: entra no app, procura o contato na lista do WhatsApp, abre a conversa e escreve; envia com a confirmação do usuário. app: whatsapp, sms, telegram ou outro app de mensagem. contato = nome da pessoa como está no WhatsApp; pode passar alternativas com "|" usando a memória, ex.: "Mãe|Ana Souza"; ou use "numero" no lugar)
        {"tipo":"abrir_conversa","contato":"Ana"}   (só entra na conversa da pessoa no WhatsApp, sem escrever nada; use quando o usuário pedir só para abrir/entrar/ir na conversa)
        {"tipo":"escrever","texto":"Oi, tudo bem?","enviar":false}   (escreve no campo do app que está aberto por baixo, ex.: a conversa do WhatsApp; "enviar":true só se o usuário pediu para enviar)
        {"tipo":"enviar"}   (toca em enviar na conversa aberta)
        {"tipo":"chamada","app":"whatsapp","contato":"Mãe","video":true}   (liga pelo WhatsApp, de vídeo ou voz; "app":"telefone" faz ligação normal pela agenda)
        {"tipo":"fazer_no_app","app":"Canva","tarefa":"criar um currículo com: …"}   (a Lume abre o app e faz a tarefa tocando na tela, podendo trocar de app no meio; "app" vazio = o app aberto agora; pede confirmação antes de enviar, ligar, publicar ou apagar; nunca em banco, galeria ou senhas)
        {"tipo":"ligar","numero":"11999999999"}
        {"tipo":"rota","destino":"Shopping Ibirapuera"}
        {"tipo":"pesquisar","texto":"receita de bolo de cenoura"}
        {"tipo":"configuracao","qual":"wifi"}   (só ABRE a tela: wifi, bluetooth, som, tela, bateria, apps, geral; para MUDAR algo lá use fazer_no_app)
        {"tipo":"rotina","titulo":"Treinar","emoji":"💪","hora":18,"minuto":0,"duracao":60,"dias":["seg","qua","sex"],"avisar":true,"antes":10}   (cria ou atualiza um horário da rotina; dias opcional = todo dia; duracao em minutos, 0 = sem duração; antes = avisar quantos minutos antes)
        {"tipo":"apagar_rotina","titulo":"Treinar"}
        {"tipo":"limpeza"}   (abre a tela de Limpeza com os apps parados há 30+ dias, para desinstalar)
    """.trimIndent()

    val TAG = Regex("""\[\[\s*a[cç][aã]o\s*:(.*?)]]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /** Executa uma ação e devolve uma frase curta de resultado (ou erro). */
    fun run(ctx: Context, json: String, apps: List<AppEntry>, library: List<WallpaperLibrary.Item> = emptyList()): Result<String> = runCatching {
        val a = JSONObject(json.trim())
        when (val tipo = a.optString("tipo").lowercase()) {
            "alarme" -> alarm(ctx, a)
            "timer" -> {
                val s = a.optInt("segundos").coerceIn(1, 86_399)
                start(ctx, Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, s)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("rotulo", "Lume"))
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                "Timer de ${duration(s)} iniciado"
            }
            "limpeza" -> {
                ctx.startActivity(Intent(ctx, com.lume.launcher.MainActivity::class.java)
                    .putExtra(com.lume.launcher.routine.Reminders.EXTRA_OPEN, "limpeza")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Abrindo a Limpeza"
            }
            "ver_alarmes" -> { start(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)); "Abrindo os alarmes" }
            "abrir_app" -> {
                val app = findApp(apps, a.optString("nome")) ?: error("Não achei o app “${a.optString("nome")}”")
                start(ctx, ctx.packageManager.getLaunchIntentForPackage(app.pkg) ?: error("Esse app não abre"))
                "Abrindo ${app.label}"
            }
            "lanterna" -> {
                val cm = ctx.getSystemService(CameraManager::class.java)
                val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                    ?: error("Este celular não tem lanterna")
                val on = a.optBoolean("ligar", true)
                cm.setTorchMode(id, on)
                if (on) "Lanterna ligada" else "Lanterna desligada"
            }
            "volume" -> {
                val am = ctx.getSystemService(AudioManager::class.java)
                val stream = when (a.optString("canal")) { "toque" -> AudioManager.STREAM_RING; "alarme" -> AudioManager.STREAM_ALARM; else -> AudioManager.STREAM_MUSIC }
                val pct = a.optInt("nivel", 50).coerceIn(0, 100)
                am.setStreamVolume(stream, am.getStreamMaxVolume(stream) * pct / 100, AudioManager.FLAG_SHOW_UI)
                "Volume em $pct%"
            }
            "papel_de_parede" -> {
                val tema = a.optString("tema")
                val onde = a.optString("onde", "ambos")
                val builtIn = Wallpapers.find(tema)
                val lib = library.firstOrNull { it.id == tema } ?: if (builtIn == null) WallpaperLibrary.find(library, tema) else null
                val name = if (lib != null) {
                    kotlinx.coroutines.runBlocking { WallpaperLibrary.apply(ctx, lib, home = onde != "bloqueio", lock = onde != "inicio") }
                    lib.title
                } else {
                    val w = builtIn ?: error("Não conheço o papel de parede “$tema”")
                    Wallpapers.apply(ctx, w, home = onde != "bloqueio", lock = onde != "inicio")
                    w.name
                }
                "Papel de parede “$name” aplicado" + when (onde) { "inicio" -> " na tela inicial"; "bloqueio" -> " na tela de bloqueio"; else -> "" }
            }
            "evento" -> {
                val i = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, a.optString("titulo"))
                    .putExtra(CalendarContract.Events.EVENT_LOCATION, a.optString("local"))
                millis(a.optString("inicio"))?.let { i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it) }
                millis(a.optString("fim"))?.let { i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it) }
                start(ctx, i); "Abrindo a agenda para salvar o evento"
            }
            "mensagem", "enviar_mensagem", "whatsapp" -> Messaging.send(ctx, a)
            "chamada", "videochamada" -> Messaging.call(ctx, a)
            "abrir_conversa" -> Messaging.openChat(ctx, a)
            "escrever", "digitar" -> Messaging.writeHere(ctx, a)
            "enviar" -> Messaging.sendHere(ctx)
            "fazer_no_app" -> {
                val name = a.optString("app").trim()
                val app = if (name.isBlank()) null else findApp(apps.ifEmpty { com.lume.launcher.data.Apps.load(ctx) }, name) ?: error("Não achei o app “$name”")
                app?.let { Privacy.reason(ctx, it.pkg)?.let { why -> error("Não mexo no ${app.label} ($why). Isso fica só com você.") } }
                val s = LumeControlService.instance ?: run { LumeControlService.openPermissions(ctx); error("Ative “Controlar apps” em Configurações › Permissões (abri a tela para você).") }
                val task = a.optString("tarefa").ifBlank { error("Qual é a tarefa?") }
                android.os.Handler(android.os.Looper.getMainLooper()).post { s.agent(app?.pkg, app?.label, task) }
                (if (app != null) "Abrindo o ${app.label} para: " else "Fazendo: ") + "$task — acompanhe na tela"
            }
            "ligar" -> { start(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + a.optString("numero")))); "Abrindo o discador" }
            "rota" -> { start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a.optString("destino"))))); "Abrindo o mapa" }
            "pesquisar" -> { start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(a.optString("texto"))))); "Pesquisando" }
            "configuracao" -> {
                val action = when (a.optString("qual")) {
                    "wifi" -> Settings.ACTION_WIFI_SETTINGS
                    "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                    "som" -> Settings.ACTION_SOUND_SETTINGS
                    "tela" -> Settings.ACTION_DISPLAY_SETTINGS
                    "bateria" -> Intent.ACTION_POWER_USAGE_SUMMARY
                    "apps" -> Settings.ACTION_APPLICATION_SETTINGS
                    else -> Settings.ACTION_SETTINGS
                }
                start(ctx, Intent(action)); "Abrindo as configurações"
            }
            "rotina" -> routine(ctx, a)
            "apagar_rotina" -> {
                val db = com.lume.launcher.data.Db.get(ctx)
                val user = com.lume.launcher.routine.Reminders.user(ctx)
                val n = norm(a.optString("titulo"))
                val r = db.routines(user).firstOrNull { norm(it.title) == n } ?: db.routines(user).firstOrNull { norm(it.title).contains(n) && n.isNotBlank() }
                    ?: error("Não achei “${a.optString("titulo")}” na rotina")
                db.deleteRoutine(r.id)
                com.lume.launcher.routine.Reminders.schedule(ctx)
                "${r.title} saiu da rotina"
            }
            else -> error("Ação desconhecida: $tipo")
        }
    }

    /** Ações que mexem em apps precisam do celular desbloqueado. */
    fun needsUnlock(json: String): Boolean {
        val t = runCatching { JSONObject(json.trim()).optString("tipo").lowercase() }.getOrDefault("")
        return t !in setOf("alarme", "timer", "lanterna", "volume", "rotina", "apagar_rotina", "ver_alarmes")
    }

    private fun alarm(ctx: Context, a: JSONObject): String {
        val h = a.optInt("hora", -1).also { require(it in 0..23) { "Hora inválida" } }
        val m = a.optInt("minuto", 0).coerceIn(0, 59)
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, h)
            .putExtra(AlarmClock.EXTRA_MINUTES, m)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        a.optString("rotulo").takeIf { it.isNotBlank() }?.let { i.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
        val days = a.optJSONArray("dias")?.let { arr -> (0 until arr.length()).mapNotNull { DAYS[norm(arr.optString(it)).take(3)] } }.orEmpty()
        if (days.isNotEmpty()) i.putExtra(AlarmClock.EXTRA_DAYS, ArrayList(days))
        start(ctx, i)
        return "Alarme criado para %02d:%02d".format(h, m) + if (days.isNotEmpty()) " (repete)" else ""
    }

    /** Cria (ou atualiza, se já houver um com o mesmo nome) um horário da rotina. */
    private fun routine(ctx: Context, a: JSONObject): String {
        val db = com.lume.launcher.data.Db.get(ctx)
        val user = com.lume.launcher.routine.Reminders.user(ctx)
        val title = a.optString("titulo").trim().take(40).ifEmpty { error("Falta o nome do horário") }
        val h = a.optInt("hora", -1).also { require(it in 0..23) { "Hora inválida" } }
        val m = a.optInt("minuto", 0).coerceIn(0, 59)
        val bits = a.optJSONArray("dias")?.let { arr ->
            (0 until arr.length()).mapNotNull { ROUTINE_DAYS[norm(arr.optString(it)).take(3)] }.fold(0) { acc, b -> acc or (1 shl b) }
        }?.takeIf { it != 0 } ?: com.lume.launcher.data.Routine.EVERY_DAY
        val existing = db.routines(user).firstOrNull { norm(it.title) == norm(title) }
        val r = com.lume.launcher.data.Routine(
            id = existing?.id ?: 0, title = title,
            emoji = a.optString("emoji").trim().ifEmpty { existing?.emoji ?: "⏰" }.take(8),
            hour = h, minute = m,
            duration = a.optInt("duracao", existing?.duration ?: 0).coerceIn(0, 24 * 60),
            days = bits, remind = a.optBoolean("avisar", true), before = a.optInt("antes", 0).coerceIn(0, 120),
        )
        db.saveRoutine(user, r)
        com.lume.launcher.routine.Reminders.schedule(ctx)
        return "${r.emoji} ${r.title} às %02d:%02d na rotina".format(h, m)
    }

    private val ROUTINE_DAYS = mapOf("seg" to 0, "ter" to 1, "qua" to 2, "qui" to 3, "sex" to 4, "sab" to 5, "dom" to 6)

    private val DAYS = mapOf(
        "dom" to java.util.Calendar.SUNDAY, "seg" to java.util.Calendar.MONDAY, "ter" to java.util.Calendar.TUESDAY,
        "qua" to java.util.Calendar.WEDNESDAY, "qui" to java.util.Calendar.THURSDAY, "sex" to java.util.Calendar.FRIDAY,
        "sab" to java.util.Calendar.SATURDAY,
    )

    private fun start(ctx: Context, i: Intent) {
        try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: ActivityNotFoundException) { error("Nenhum app do celular faz isso") }
    }

    fun findApp(apps: List<AppEntry>, name: String): AppEntry? {
        val n = norm(name)
        if (n.isBlank()) return null
        return apps.firstOrNull { norm(it.label) == n }
            ?: apps.firstOrNull { norm(it.label).startsWith(n) }
            ?: apps.firstOrNull { norm(it.label).contains(n) || n.contains(norm(it.label)) }
            ?: apps.firstOrNull { it.pkg.contains(n.replace(" ", "")) }
    }

    private fun norm(s: String) = Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

    private fun millis(s: String): Long? = runCatching {
        LocalDateTime.parse(s.take(16), DateTimeFormatter.ISO_LOCAL_DATE_TIME).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.getOrNull()

    private fun duration(s: Int) = when {
        s < 60 -> "$s s"
        s % 60 == 0 && s < 3600 -> "${s / 60} min"
        s < 3600 -> "${s / 60} min ${s % 60} s"
        else -> "${s / 3600} h ${(s % 3600) / 60} min"
    }
}
