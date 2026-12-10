package com.lume.launcher.agent

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.widget.Toast
import org.json.JSONObject
import java.text.Normalizer

/**
 * Mandar mensagem: acha o contato na agenda e abre a conversa no WhatsApp (ou SMS)
 * já com o texto escrito. O envio fica com o usuário, que confere e toca em enviar.
 */
object Messaging {

    class Contact(val name: String, val number: String)

    fun send(ctx: Context, a: JSONObject): String {
        val app = norm(a.optString("app", "whatsapp")).ifBlank { "whatsapp" }
        val text = a.optString("texto").trim()
        val who = a.optString("contato").trim()
        val rawNumber = a.optString("numero").filter { it.isDigit() || it == '+' }

        // WhatsApp: entra no próprio app, procura na lista dele, abre a conversa e escreve.
        if ((app.startsWith("whats") || app.startsWith("zap")) && who.isNotBlank() && rawNumber.isBlank()) {
            val (pkg, service) = whatsappControl(ctx)
            if (text.isBlank()) {
                // Pediu só para entrar na conversa: entra e não pergunta mensagem nenhuma.
                val names = who.split("|").map { it.trim() }.filter { it.isNotBlank() }
                android.os.Handler(android.os.Looper.getMainLooper()).post { service.whatsappOpen(pkg, names) }
                return "Abrindo a conversa com ${names.first()} no WhatsApp"
            }
            val names = who.split("|").map { it.trim() }.filter { it.isNotBlank() }
            val auto = com.lume.launcher.data.Prefs(ctx).autoSend
            android.os.Handler(android.os.Looper.getMainLooper()).post { service.whatsapp(pkg, names, text, auto) }
            return "Entrando no WhatsApp para escrever para ${names.first()} — acompanhe na tela" +
                if (auto) "; eu envio quando terminar" else "; no fim eu pergunto se pode enviar"
        }

        val contact: Contact? = when {
            rawNumber.count { it.isDigit() } >= 8 -> Contact(who.ifBlank { rawNumber }, rawNumber)
            who.filter { it.isDigit() }.length >= 8 && who.none { it.isLetter() } -> Contact(who, who)
            who.isBlank() -> null
            else -> {
                if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                    ctx.startActivity(Intent(ctx, ContactsPermissionActivity::class.java)
                        .putExtra(ContactsPermissionActivity.EXTRA_JSON, a.toString())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return "Permita o acesso aos contatos para eu achar “${who.substringBefore("|")}”; depois eu abro a conversa"
                }
                find(ctx, who)
            }
        }

        return when {
            app.startsWith("whats") || app.startsWith("zap") -> whatsapp(ctx, contact, text)
            app == "sms" || app.startsWith("mensage") || app.startsWith("torpedo") -> sms(ctx, contact, text)
            else -> share(ctx, app, text)
        }
    }

    /** WhatsApp instalado, liberado e com "Controlar apps" ligado. */
    private fun whatsappControl(ctx: Context): Pair<String, LumeControlService> {
        val pkg = LumeControlService.WHATSAPP.firstOrNull { installed(ctx, it) } ?: error("O WhatsApp não está instalado")
        if (pkg !in com.lume.launcher.data.Prefs(ctx).allowedApps) error("O WhatsApp não está liberado. Libere em Configurações › Apps liberados.")
        val service = LumeControlService.instance ?: run {
            LumeControlService.openPermissions(ctx)
            error("Para eu mexer no WhatsApp, ative “Controlar apps” em Configurações › Permissões (abri a tela para você). Não fiz nada ainda.")
        }
        return pkg to service
    }

    /** Só abre a conversa com a pessoa (sem escrever). */
    fun openChat(ctx: Context, a: JSONObject): String {
        val who = a.optString("contato").trim().ifBlank { error("Conversa com quem?") }
        val (pkg, service) = whatsappControl(ctx)
        val names = who.split("|").map { it.trim() }.filter { it.isNotBlank() }
        android.os.Handler(android.os.Looper.getMainLooper()).post { service.whatsappOpen(pkg, names) }
        return "Abrindo a conversa com ${names.first()} no WhatsApp"
    }

    /** Escreve no campo do app aberto por baixo (ex.: a conversa do WhatsApp) e, se pedido, envia. */
    fun writeHere(ctx: Context, a: JSONObject): String {
        val s = LumeControlService.instance ?: run { LumeControlService.openPermissions(ctx); error("Ative “Controlar apps” em Configurações › Permissões.") }
        val text = a.optString("texto").trim().ifBlank { error("O que eu escrevo?") }
        val pkg = s.appBelow() ?: error("Não tem nenhum app aberto por baixo para eu escrever")
        if (pkg !in com.lume.launcher.data.Prefs(ctx).allowedApps) error("Esse app não está liberado. Libere em Configurações › Apps liberados.")
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        main.post { s.writeBelow(text) }
        if (a.optBoolean("enviar", false)) { main.postDelayed({ s.sendBelow() }, 500); return "Escrevi e enviei: “$text”" }
        return "Escrevi: “$text” — diga “envie” para mandar"
    }

    fun sendHere(ctx: Context): String {
        val s = LumeControlService.instance ?: error("Ative “Controlar apps” em Configurações › Permissões.")
        android.os.Handler(android.os.Looper.getMainLooper()).post { s.sendBelow() }
        return "Enviando"
    }

    /** Ligação: pelo WhatsApp (vídeo ou voz), entrando no app; ou ligação normal pela agenda. */
    fun call(ctx: Context, a: JSONObject): String {
        val app = norm(a.optString("app", "whatsapp")).ifBlank { "whatsapp" }
        val who = a.optString("contato").trim().ifBlank { error("Para quem é a ligação?") }
        val video = a.optBoolean("video", false)
        if (app.startsWith("whats") || app.startsWith("zap")) {
            val (pkg, service) = whatsappControl(ctx)
            val names = who.split("|").map { it.trim() }.filter { it.isNotBlank() }
            val auto = com.lume.launcher.data.Prefs(ctx).autoSend
            android.os.Handler(android.os.Looper.getMainLooper()).post { service.whatsappCall(pkg, names, video, auto) }
            return "Entrando no WhatsApp para ligar ${if (video) "por vídeo" else "por voz"} para ${names.first()} — acompanhe na tela"
        }
        val number = a.optString("numero").ifBlank {
            if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                LumeControlService.openPermissions(ctx); error("Libere “Contatos” em Configurações › Permissões para eu achar a pessoa.")
            }
            find(ctx, who).number
        }
        val direct = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        ctx.startActivity(Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + number.filter { it.isDigit() || it == '+' }))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return if (direct) "Ligando para $who" else "Número de $who no discador — toque em ligar"
    }

    private fun whatsapp(ctx: Context, c: Contact?, text: String): String {
        val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { installed(ctx, it) }
            ?: error("O WhatsApp não está instalado")
        val uri = if (c != null) "https://api.whatsapp.com/send?phone=${waNumber(ctx, c.number)}&text=${Uri.encode(text)}"
            else "https://api.whatsapp.com/send?text=${Uri.encode(text)}"
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return if (c != null) "Conversa com ${c.name} aberta no WhatsApp com a mensagem escrita — é só conferir e tocar em enviar"
            else "WhatsApp aberto com a mensagem escrita — escolha a conversa e envie"
    }

    private fun sms(ctx: Context, c: Contact?, text: String): String {
        val c2 = c ?: error("Para quem é a mensagem?")
        ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + c2.number.filter { it.isDigit() || it == '+' }))
            .putExtra("sms_body", text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "SMS para ${c2.name} escrito — é só conferir e tocar em enviar"
    }

    /** Outros apps (Telegram, Instagram…): abre o compartilhar do app com o texto, e o usuário escolhe a conversa. */
    private fun share(ctx: Context, app: String, text: String): String {
        val known = mapOf("telegram" to "org.telegram.messenger", "instagram" to "com.instagram.android",
            "messenger" to "com.facebook.orca", "signal" to "org.thoughtcrime.securesms")
        val pkg = known.entries.firstOrNull { app.startsWith(it.key) }?.value?.takeIf { installed(ctx, it) }
            ?: ctx.packageManager.getInstalledApplications(0).firstOrNull {
                norm(ctx.packageManager.getApplicationLabel(it).toString()).startsWith(app)
            }?.packageName
            ?: error("Não achei o app “$app”")
        ctx.startActivity(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Mensagem pronta no app — escolha a conversa e envie"
    }

    /** Procura na agenda. Aceita alternativas separadas por "|" (ex.: "Mãe|Ana Souza"). */
    fun find(ctx: Context, query: String): Contact {
        val all = mutableListOf<Contact>()
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY),
            null, null, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC"
        )?.use { c -> while (c.moveToNext()) {
            val n = c.getString(0) ?: continue; val p = c.getString(1) ?: continue
            all += Contact(n, p)
        } }
        if (all.isEmpty()) error("Não achei nenhum contato com telefone no celular")

        val queries = query.split("|").map { clean(it) }.filter { it.isNotBlank() }.flatMap { aliases(it) }.map { clean(it) }.distinct()
        val scored = all.map { c -> c to queries.maxOf { score(norm(c.name), it) } }.filter { it.second > 0 }
        val best = scored.maxOfOrNull { it.second } ?: error("Não achei “${query.substringBefore("|")}” nos seus contatos. Como está salvo na agenda?")
        val top = scored.filter { it.second == best }.map { it.first }.distinctBy { norm(it.name) }
        if (top.size > 1) error("Achei mais de um contato: ${top.take(4).joinToString { it.name }}. Qual deles?")
        return top.first()
    }

    /** Formas de procurar um nome (o original e apelidos de família: mãe → mamãe, mainha…). */
    fun queryForms(raw: String): List<String> {
        val c = clean(raw)
        val shown = raw.trim().replace(Regex("""^(?i)(minha|meu|a|o|pra|para|pro)\s+"""), "")
        return (listOf(shown) + aliases(c)).filter { it.isNotBlank() }.distinctBy { norm(it) }
    }

    fun cleanName(s: String) = clean(s)

    fun score(name: String, q: String): Int {
        val words = name.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        val qWords = q.split(" ").filter { it.isNotBlank() }
        return when {
            name == q || words.joinToString(" ") == q -> 100
            words.take(qWords.size) == qWords -> 85
            qWords.all { it in words } -> 75
            q.length >= 3 && name.startsWith(q) -> 60
            q.length >= 4 && name.contains(q) -> 40
            else -> 0
        }
    }

    private val FAMILY = listOf(
        listOf("Mãe", "Mamãe", "Mainha", "Mami", "Mom"), listOf("Pai", "Papai", "Painho", "Papi", "Dad"),
        listOf("Vó", "Vovó", "Avó"), listOf("Vô", "Vovô", "Avô"), listOf("Irmã", "Mana", "Maninha"), listOf("Irmão", "Mano", "Maninho"),
        listOf("Esposa", "Amor", "Vida"), listOf("Marido", "Esposo", "Amor", "Vida"),
        listOf("Tia", "Titia"), listOf("Tio", "Titio"), listOf("Filha"), listOf("Filho"),
    )

    /** Formas com acento (para digitar na busca do app); compara sem acento. */
    private fun aliases(q: String): List<String> = listOf(q) + FAMILY.filter { g -> g.any { norm(it) == q } }.flatten().filter { norm(it) != q }

    private fun clean(s: String) = norm(s).replace(Regex("^(minha|meu|a|o|pra|para|pro)\\s+"), "").replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ").trim()

    /** Número no formato do WhatsApp (com código do país). Celulares brasileiros sem +55 ganham o 55. */
    fun waNumber(ctx: Context, raw: String): String {
        var d = raw.filter { it.isDigit() }
        if (raw.trim().startsWith("+")) return d
        if (d.startsWith("00")) return d.drop(2)
        val br = ctx.getSystemService(android.telephony.TelephonyManager::class.java)
            ?.let { (it.simCountryIso.ifBlank { it.networkCountryIso }).lowercase() }.let { it.isNullOrBlank() || it == "br" }
        if (!br) return d
        if (d.startsWith("0")) { d = d.drop(1); if (d.length >= 12) d = d.drop(2) } // 0 + operadora (ex.: 015 11 9…)
        return if (d.length in 10..11) "55$d" else d
    }

    private fun installed(ctx: Context, pkg: String) =
        runCatching { ctx.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    private fun norm(s: String) = Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
}

/** Tela invisível que só pede a permissão de Contatos e, se der certo, termina de mandar a mensagem. */
class ContactsPermissionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val json = intent.getStringExtra(EXTRA_JSON)
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && json != null) {
            runCatching { Messaging.send(this, JSONObject(json)) }
                .onFailure { Toast.makeText(this, it.message, Toast.LENGTH_LONG).show() }
        } else Toast.makeText(this, "Sem acesso aos contatos não consigo achar a pessoa.", Toast.LENGTH_LONG).show()
        finish()
    }

    companion object { const val EXTRA_JSON = "lume_msg_json" }
}
