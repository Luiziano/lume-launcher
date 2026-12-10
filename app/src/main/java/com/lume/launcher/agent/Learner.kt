package com.lume.launcher.agent

import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Modo aprendizagem: enquanto você usa o celular, a Lume anota ONDE você toca em cada app
 * (o nome do botão e a tela), nunca o que você digita, senhas ou o conteúdo das conversas.
 * Bancos, galeria e senhas ficam de fora (ver [Privacy]). Tudo fica só no celular.
 * Com isso ela monta um "manual" de cada app e usa quando você pede para ela fazer algo lá.
 */
object Learner {

    private const val MAX_TRACES = 25
    private const val MAX_RECIPES = 15
    private const val MAX_TAPS = 120

    private var data: JSONObject? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Sessão atual (app aberto agora e a sequência de toques nele).
    private var curPkg: String? = null
    private var curScreen: String = ""
    private val trace = mutableListOf<String>()
    private var lastEvent = 0L

    /** Enquanto o agente está tocando sozinho, não aprende com os próprios toques. */
    @Volatile var paused = false

    private fun file(ctx: Context) = File(ctx.filesDir, "learned.json")

    private fun load(ctx: Context): JSONObject = data ?: runCatching { JSONObject(file(ctx).readText()) }.getOrElse { JSONObject() }
        .also { if (!it.has("apps")) it.put("apps", JSONObject()); data = it }

    private fun save(ctx: Context) {
        val snapshot = synchronized(this) { load(ctx).toString() }
        io.launch { runCatching { file(ctx).writeText(snapshot) } }
    }

    private fun app(ctx: Context, pkg: String): JSONObject = load(ctx).getJSONObject("apps").let { apps ->
        apps.optJSONObject(pkg) ?: JSONObject().put("taps", JSONObject()).put("traces", JSONArray()).put("recipes", JSONArray())
            .put("notes", "").put("notesAt", 0L).put("newSince", 0).also { apps.put(pkg, it) }
    }

    // ---------------- Observar ----------------

    fun onEvent(ctx: Context, e: AccessibilityEvent) {
        if (paused || !com.lume.launcher.data.Prefs(ctx).learning) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == ctx.packageName || Privacy.isChrome(pkg)) return
        val now = System.currentTimeMillis()
        synchronized(this) {
            if (pkg != curPkg || now - lastEvent > 45_000) flush(ctx)
            lastEvent = now
            if (Privacy.isBlocked(ctx, pkg)) { curPkg = null; return } // nem olha
            if (curPkg == null) { curPkg = pkg; curScreen = "" }
            when (e.eventType) {
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                    val cls = e.className?.toString()?.substringAfterLast('.')?.removeSuffix("Activity")?.takeIf { it.isNotBlank() && !it.contains("Layout") && !it.contains("View") }
                    if (cls != null && cls != curScreen) curScreen = cls
                }
                AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                    val label = label(e) ?: return
                    val long = if (e.eventType == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) " (segurar)" else ""
                    val step = (if (curScreen.isNotBlank()) "[$curScreen] " else "") + "“$label”$long"
                    if (trace.lastOrNull() != step) trace += step
                    val a = app(ctx, pkg)
                    val taps = a.getJSONObject("taps")
                    taps.put(step, taps.optInt(step) + 1)
                    if (taps.length() > MAX_TAPS) { // esquece os menos usados
                        val keep = taps.keys().asSequence().toList().sortedByDescending { taps.optInt(it) }.take(MAX_TAPS * 3 / 4).toSet()
                        taps.keys().asSequence().toList().filter { it !in keep }.forEach { taps.remove(it) }
                    }
                    if (trace.size >= 14) flush(ctx)
                }
            }
        }
    }

    /** Nome do que foi tocado, sem guardar conteúdo pessoal comprido nem números. */
    private fun label(e: AccessibilityEvent): String? {
        val src: AccessibilityNodeInfo? = e.source
        if (src != null && (src.isPassword || src.isEditable)) return null
        val raw = src?.contentDescription?.toString()
            ?: e.contentDescription?.toString()
            ?: src?.text?.toString()?.takeIf { it.length <= 40 }
            ?: e.text.firstOrNull()?.toString()?.takeIf { it.length <= 40 }
            ?: src?.viewIdResourceName?.substringAfter("/")?.replace('_', ' ')
            ?: firstChildText(src)
            ?: return null
        val clean = raw.replace('\n', ' ').replace(Regex("""\d{4,}"""), "#").trim().take(40)
        return clean.takeIf { it.length >= 2 }
    }

    private fun firstChildText(n: AccessibilityNodeInfo?): String? {
        if (n == null) return null
        for (i in 0 until minOf(n.childCount, 6)) {
            val c = n.getChild(i) ?: continue
            (c.contentDescription ?: c.text)?.toString()?.takeIf { it.isNotBlank() && it.length <= 40 }?.let { return it }
        }
        return null
    }

    private fun flush(ctx: Context) {
        val pkg = curPkg
        if (pkg != null && trace.size >= 2) {
            val a = app(ctx, pkg)
            val traces = a.getJSONArray("traces")
            traces.put(trace.joinToString(" → "))
            while (traces.length() > MAX_TRACES) traces.remove(0)
            a.put("newSince", a.optInt("newSince") + 1)
            a.put("label", appLabel(ctx, pkg))
            save(ctx)
            maybeDigest(ctx, pkg, a)
        }
        trace.clear(); curPkg = null; curScreen = ""
    }

    // ---------------- Organizar o que aprendeu (a IA escreve o "manual" do app) ----------------

    @Volatile private var digesting = false

    private fun maybeDigest(ctx: Context, pkg: String, a: JSONObject) {
        val due = a.optInt("newSince") >= 6 && System.currentTimeMillis() - a.optLong("notesAt") > 12 * 3600_000L
        if (due && !digesting) io.launch { digest(ctx, pkg) }
    }

    /** Resume os toques num manual curto do app. Também chamado pelo botão "Organizar agora". */
    suspend fun digest(ctx: Context, pkg: String): Boolean {
        if (digesting || !com.lume.launcher.ai.Brain.anyReady(ctx)) return false
        digesting = true
        try {
            val (label, material, oldNotes) = synchronized(this) {
                val a = app(ctx, pkg)
                Triple(a.optString("label", pkg), rawKnowledge(a), a.optString("notes"))
            }
            if (material.isBlank()) return false
            val prompt = """
                Estes são registros de como o usuário usa o app "$label" no celular dele (botões que ele tocou, em ordem, e as telas entre colchetes).
                $material
                ${if (oldNotes.isNotBlank()) "Manual anterior:\n$oldNotes" else ""}
                Escreva um MANUAL curto deste app para um robô que vai tocar na tela pelo usuário: até 10 linhas no formato
                "Para <objetivo>: <passo> → <passo> …", usando os nomes exatos dos botões. Inclua só o que os registros mostram.
                Não inclua nomes de pessoas nem textos pessoais. Responda só o manual.
            """.trimIndent()
            val out = com.lume.launcher.ai.Brain.chat(ctx, "Você organiza o aprendizado da Lume. Seja curto e prático.",
                listOf(com.lume.launcher.data.ChatMessage(-1, "user", prompt, System.currentTimeMillis())))
            synchronized(this) {
                app(ctx, pkg).put("notes", out.trim().take(1200)).put("notesAt", System.currentTimeMillis()).put("newSince", 0)
            }
            save(ctx)
            return true
        } catch (_: Exception) { return false } finally { digesting = false }
    }

    private fun rawKnowledge(a: JSONObject): String {
        val taps = a.optJSONObject("taps") ?: JSONObject()
        val top = taps.keys().asSequence().toList().sortedByDescending { taps.optInt(it) }.take(25)
            .joinToString("\n") { "- $it (${taps.optInt(it)}x)" }
        val traces = a.optJSONArray("traces") ?: JSONArray()
        val recent = (maxOf(0, traces.length() - 10) until traces.length()).joinToString("\n") { "• " + traces.getString(it) }
        return listOf(if (top.isNotBlank()) "Botões mais tocados:\n$top" else "", if (recent.isNotBlank()) "Sequências recentes:\n$recent" else "")
            .filter { it.isNotBlank() }.joinToString("\n")
    }

    // ---------------- Usar o que aprendeu ----------------

    /** O que a Lume sabe sobre esse app, para o agente usar. */
    fun knowledge(ctx: Context, pkg: String, task: String): String = synchronized(this) {
        val a = load(ctx).getJSONObject("apps").optJSONObject(pkg) ?: return ""
        val words = task.lowercase().split(Regex("\\W+")).filter { it.length > 3 }.toSet()
        val recipes = a.optJSONArray("recipes") ?: JSONArray()
        val rel = (0 until recipes.length()).map { recipes.getJSONObject(it) }
            .sortedByDescending { r -> words.count { r.optString("task").lowercase().contains(it) } }.take(4)
            .joinToString("\n") { "• Tarefa “${it.optString("task")}”: ${it.optString("steps")}" }
        val taps = a.optJSONObject("taps") ?: JSONObject()
        val top = taps.keys().asSequence().toList().sortedByDescending { taps.optInt(it) }.take(15).joinToString("; ")
        listOf(
            a.optString("notes").takeIf { it.isNotBlank() }?.let { "Manual aprendido:\n$it" },
            rel.takeIf { it.isNotBlank() }?.let { "Tarefas que já deram certo aqui:\n$it" },
            top.takeIf { it.isNotBlank() }?.let { "Onde o usuário mais toca: $it" },
        ).filterNotNull().joinToString("\n")
    }

    /** O agente terminou uma tarefa com sucesso: guarda o caminho como "receita". */
    fun recipe(ctx: Context, pkg: String, task: String, steps: List<String>) {
        if (steps.isEmpty() || Privacy.isBlocked(ctx, pkg)) return
        synchronized(this) {
            val a = app(ctx, pkg)
            a.put("label", appLabel(ctx, pkg))
            val r = a.getJSONArray("recipes")
            r.put(JSONObject().put("task", task.take(120)).put("steps", steps.joinToString(" → ").take(600)).put("at", System.currentTimeMillis()))
            while (r.length() > MAX_RECIPES) r.remove(0)
        }
        save(ctx)
    }

    // ---------------- Tela de Configurações ----------------

    data class AppInfo(val pkg: String, val label: String, val taps: Int, val traces: Int, val recipes: Int, val notes: String)

    fun summary(ctx: Context): List<AppInfo> = synchronized(this) {
        val apps = load(ctx).getJSONObject("apps")
        apps.keys().asSequence().toList().map { pkg ->
            val a = apps.getJSONObject(pkg)
            val taps = a.optJSONObject("taps") ?: JSONObject()
            AppInfo(pkg, a.optString("label").ifBlank { appLabel(ctx, pkg) }, taps.keys().asSequence().sumOf { taps.optInt(it) },
                a.optJSONArray("traces")?.length() ?: 0, a.optJSONArray("recipes")?.length() ?: 0, a.optString("notes"))
        }.sortedByDescending { it.taps + it.recipes * 5 }
    }

    fun forget(ctx: Context, pkg: String?) {
        synchronized(this) {
            if (pkg == null) load(ctx).put("apps", JSONObject()) else load(ctx).getJSONObject("apps").remove(pkg)
            if (pkg == null || pkg == curPkg) { trace.clear(); curPkg = null }
        }
        save(ctx)
    }

    private fun appLabel(ctx: Context, pkg: String) = runCatching {
        val pm = ctx.packageManager; pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
}
