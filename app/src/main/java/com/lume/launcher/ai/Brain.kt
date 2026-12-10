package com.lume.launcher.ai

import android.content.Context
import com.lume.launcher.data.ChatMessage
import com.lume.launcher.data.Prefs
import org.json.JSONObject
import java.time.LocalDate

/**
 * O "cérebro" da Lume: várias IAs em fila, da melhor para a mais simples.
 * Usa sempre a primeira que está disponível; quando a cota dela acaba (ou ela cai),
 * passa para a próxima sozinha e volta para a melhor assim que a cota renova.
 */
object Brain {

    class Provider(
        val id: String,
        val name: String,
        val company: String,
        /** "gemini" ou "openai" (formato compatível com a OpenAI). */
        val kind: String,
        val baseUrl: String,
        /** Modelos para tentar, em ordem (se um sair do ar, usa o seguinte). */
        val models: List<String>,
        val keyName: String,
        val signup: String,
        val note: String,
        val extra: JSONObject? = null,
        val inlineSystem: Boolean = false,
    )

    /**
     * Ranking padrão (melhor primeiro). Pesquisado em dez/2026 em sites oficiais e listas do GitHub:
     * só empresas grandes com uso grátis que SE RENOVA (por minuto, dia ou mês), sem crédito que acaba.
     */
    val ALL = listOf(
        Provider("gemini_flash", "Gemini Flash", "Google", "gemini", "", listOf("gemini-flash-latest", "gemini-2.5-flash"),
            "gemini", "https://aistudio.google.com/apikey", "A mais inteligente. Cota grátis renova todo dia (meia-noite do Pacífico)."),
        Provider("groq_big", "GPT-OSS 120B", "Groq", "openai", "https://api.groq.com/openai/v1", listOf("openai/gpt-oss-120b"),
            "groq", "https://console.groq.com/keys", "Muito rápida. Grátis: ~30 pedidos/min e ~1.000/dia, renova todo dia.",
            JSONObject().put("reasoning_effort", "low")),
        Provider("nvidia", "Kimi / Mistral Large / Nemotron", "NVIDIA", "openai", "https://integrate.api.nvidia.com/v1",
            listOf("mistralai/mistral-large-4-1t-a52b", "moonshotai/kimi-k3.1-pro", "nvidia/nemotron-3-ultra-550b-a55b", "z-ai/glm-5.3-flash"),
            "nvidia", "https://build.nvidia.com/settings/api-keys", "Modelos grandes. Grátis: 40 pedidos por minuto, sem limite diário fixo."),
        Provider("mistral", "Mistral Medium / Small", "Mistral", "openai", "https://api.mistral.ai/v1",
            listOf("mistral-medium-latest", "mistral-small-latest"),
            "mistral", "https://console.mistral.ai/api-keys", "A Mistral passou a exigir pagamento para usar a API (dez/2026). Fica desligada; ligue só se você ativar o plano pago."),
        Provider("gemini_lite", "Gemini Flash-Lite", "Google", "gemini", "", listOf("gemini-flash-lite-latest", "gemini-2.5-flash-lite"),
            "gemini", "https://aistudio.google.com/apikey", "A que a Lume já usava; cota grátis maior, renova todo dia."),
        Provider("cloudflare", "GPT-OSS / Llama", "Cloudflare", "openai", "",
            listOf("@cf/openai/gpt-oss-120b", "@cf/meta/llama-3.3-70b-instruct-fp8-fast"),
            "cloudflare", "https://dash.cloudflare.com/profile/api-tokens", "10.000 “neurons” grátis por dia (renova à meia-noite UTC). Precisa do ID da conta e de um token com permissão Workers AI."),
        Provider("cohere", "Command A", "Cohere", "openai", "https://api.cohere.ai/compatibility/v1", listOf("command-a-03-2025", "command-r-plus"),
            "cohere", "https://dashboard.cohere.com/api-keys", "Chave de teste grátis: 1.000 pedidos por mês (renova todo mês), uso pessoal."),
        Provider("gemma", "Gemma", "Google", "openai", "https://generativelanguage.googleapis.com/v1beta/openai",
            listOf("gemma-4-31b-it"),
            "gemini", "https://aistudio.google.com/apikey", "Mesma chave do Gemini, cota separada e grande. Mais simples, ótima reserva.",
            inlineSystem = true),
        Provider("groq_small", "Qwen / GPT-OSS 20B", "Groq", "openai", "https://api.groq.com/openai/v1",
            listOf("qwen/qwen3-32b", "openai/gpt-oss-20b", "llama-3.1-8b-instant"),
            "groq", "https://console.groq.com/keys", "Mesma chave da Groq; cota separada por modelo."),
        Provider("openrouter", "Modelos grátis", "OpenRouter", "openai", "https://openrouter.ai/api/v1",
            listOf("openrouter/free", "nvidia/nemotron-3-ultra-550b-a55b:free", "google/gemma-4-31b-it:free"),
            "openrouter", "https://openrouter.ai/settings/keys", "Reserva: ~50 pedidos/dia grátis (1.000 se tiver US$10 de crédito)."),
        Provider("custom", "Outra IA (sua)", "Personalizada", "openai", "", emptyList(),
            "custom", "", "Qualquer IA no formato da OpenAI: endereço, chave e modelo."),
    )

    /** Estado de uma IA para a tela de Configurações. */
    data class Status(val provider: Provider, val hasKey: Boolean, val blockedUntil: Long, val reason: String?, val usesToday: Int, val lastOk: Long)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("lume_ai", Context.MODE_PRIVATE)

    fun order(ctx: Context): List<Provider> {
        val saved = sp(ctx).getString("order", null)?.split(",")?.mapNotNull { id -> ALL.firstOrNull { it.id == id } } ?: emptyList()
        // IAs novas (de uma atualização) entram na posição do ranking padrão, não no fim.
        val out = saved.toMutableList()
        ALL.forEachIndexed { i, p -> if (p !in out) out.add(i.coerceAtMost(out.size), p) }
        return out
    }

    fun setOrder(ctx: Context, ids: List<String>) = sp(ctx).edit().putString("order", ids.joinToString(",")).apply()

    fun isOn(ctx: Context, p: Provider) = sp(ctx).getBoolean("on_${p.id}", p.id != "mistral")
    fun setOn(ctx: Context, p: Provider, on: Boolean) = sp(ctx).edit().putBoolean("on_${p.id}", on).apply()

    fun key(ctx: Context, p: Provider): String {
        val prefs = Prefs(ctx)
        Endpoints.init(ctx)
        return when (p.keyName) {
            "gemini" -> Endpoints.keyOr(prefs.geminiKey)
            "groq" -> Endpoints.keyOr(prefs.groqKey)
            "openrouter" -> Endpoints.keyOr(prefs.openrouterKey)
            "nvidia", "mistral", "cohere" -> Endpoints.keyOr(prefs.aiKey(p.keyName))
            // Token próprio da Cloudflare só vale junto com o ID da conta; senão vai pelo porteiro.
            "cloudflare" -> prefs.aiKey("cloudflare").takeIf { it.isNotBlank() && prefs.aiKey("cloudflare_account").isNotBlank() } ?: Endpoints.keyOr("")
            "custom" -> prefs.customAiKey
            else -> ""
        }
    }

    private fun cloudflareAccount(ctx: Context) = Prefs(ctx).aiKey("cloudflare_account")

    /** Essa IA já funciona sem colar chave (pelo porteiro protegido da Lume). */
    fun embedded(p: Provider): Boolean = p.keyName != "custom" && Endpoints.hasProxy

    private fun usable(ctx: Context, p: Provider): Boolean {
        if (key(ctx, p).isBlank() || !isOn(ctx, p)) return false
        if (p.id == "custom") { val pr = Prefs(ctx); if (pr.customAiUrl.isBlank() || pr.customAiModel.isBlank()) return false }
        if (p.id == "cloudflare" && key(ctx, p) != Endpoints.PROXY && cloudflareAccount(ctx).isBlank()) return false
        return true
    }

    fun anyReady(ctx: Context) = ALL.any { usable(ctx, it) }

    fun statuses(ctx: Context): List<Status> {
        val s = sp(ctx); val today = LocalDate.now().toString()
        return order(ctx).map { p ->
            Status(p, usable(ctx, p), s.getLong("until_${p.id}", 0), s.getString("why_${p.id}", null),
                if (s.getString("day_${p.id}", "") == today) s.getInt("uses_${p.id}", 0) else 0, s.getLong("ok_${p.id}", 0))
        }
    }

    /** Nome da IA que respondeu por último (para mostrar, se quiser). */
    @Volatile var lastUsed: String? = null
        private set

    fun cancel() { Gemini.cancel(); OpenAiCompat.cancel() }

    /** Libera todas (ex.: depois de trocar uma chave). */
    fun resetBlocks(ctx: Context) {
        val e = sp(ctx).edit(); ALL.forEach { e.remove("until_${it.id}"); e.remove("why_${it.id}") }; e.apply()
    }

    /**
     * Pergunta à melhor IA disponível. Se ela falhar por cota/limite/queda, tenta a próxima,
     * sem você perceber. Só dá erro se TODAS falharem.
     */
    suspend fun chat(ctx: Context, system: String, history: List<ChatMessage>, onText: (String) -> Unit = {}): String {
        val now = System.currentTimeMillis()
        val all = order(ctx).filter { usable(ctx, it) }
        if (all.isEmpty()) throw Gemini.GeminiException("Nenhuma IA ativada. Coloque uma chave em Configurações › Inteligência artificial.")
        // As bloqueadas vão para o fim (ainda tentamos, como último recurso, a que libera primeiro).
        val (free, blocked) = all.partition { sp(ctx).getLong("until_${it.id}", 0) <= now }
        // Como último recurso, ainda tenta as 2 que liberam primeiro (sem demorar tentando todas).
        val queue = free + blocked.sortedBy { sp(ctx).getLong("until_${it.id}", 0) }.take(2)
        val errors = mutableListOf<String>()
        for (p in queue) {
            val models = if (p.id == "custom") listOf(Prefs(ctx).customAiModel) else rotate(p.models, sp(ctx).getString("model_${p.id}", null))
            for (model in models) {
                try {
                    onText("")
                    val text = call(ctx, p, model, system, history, onText)
                    ok(ctx, p, model)
                    return text
                } catch (e: Exception) {
                    val (code, msg, retry) = when (e) {
                        is OpenAiCompat.ApiException -> Triple(e.code, e.message.orEmpty(), e.retryAfterSec)
                        is Gemini.GeminiException -> Triple(e.code, e.message.orEmpty(), null)
                        else -> Triple(0, e.message.orEmpty(), null)
                    }
                    if (code == -1 || msg == "Resposta cancelada.") throw Gemini.GeminiException("Resposta cancelada.", -1)
                    val m = msg.lowercase()
                    val modelGone = code == 404 || code == 410 || (m.contains("model") && listOf("not found", "does not exist", "decommission", "not supported", "no such", "unknown", "invalid model", "end of life", "deprecated").any { m.contains(it) })
                    if (modelGone) { errors += "${p.name}/$model: modelo indisponível"; continue } // tenta o próximo modelo da mesma IA
                    // Modelo lotado ou lento agora: os outros modelos da mesma empresa costumam estar livres.
                    val busy = code == 503 || code == 504 || code == 0 || m.contains("overload") || m.contains("high demand") || m.contains("demorou") || m.contains("timed out") || m.contains("timeout")
                    if (busy && model != models.last()) { errors += "${p.name}/$model: ocupado"; continue }
                    block(ctx, p, code, m, retry)
                    errors += "${p.name}: ${msg.take(80)}"
                    break // próxima IA
                }
            }
        }
        throw Gemini.GeminiException("Todas as IAs falharam agora. Tente de novo em alguns minutos.\n" + errors.joinToString("\n"))
    }

    private fun rotate(models: List<String>, first: String?) = if (first != null && first in models) listOf(first) + (models - first) else models

    private suspend fun call(ctx: Context, p: Provider, model: String, system: String, history: List<ChatMessage>, onText: (String) -> Unit): String {
        val key = key(ctx, p)
        return when (p.kind) {
            "gemini" -> Gemini.chat(key, model, system, history, onText)
            else -> {
                val base = when {
                    p.id == "custom" -> Prefs(ctx).customAiUrl
                    key == Endpoints.PROXY -> if (p.id == "gemma") Endpoints.gemini(key) + "/v1beta/openai" else Endpoints.route(p.keyName)
                    p.id == "cloudflare" -> "https://api.cloudflare.com/client/v4/accounts/${cloudflareAccount(ctx)}/ai/v1"
                    else -> p.baseUrl
                }
                // Corta o histórico para caber nas cotas menores (Groq grátis: ~8 mil tokens por minuto).
                val h = if (p.id.startsWith("groq")) history.takeLast(8) else history
                OpenAiCompat.chat(base, key, model, system, h, p.extra, p.inlineSystem, onText)
            }
        }
    }

    private fun ok(ctx: Context, p: Provider, model: String) {
        val s = sp(ctx); val today = LocalDate.now().toString()
        val uses = if (s.getString("day_${p.id}", "") == today) s.getInt("uses_${p.id}", 0) else 0
        s.edit().putString("day_${p.id}", today).putInt("uses_${p.id}", uses + 1).putLong("ok_${p.id}", System.currentTimeMillis())
            .putString("model_${p.id}", model).remove("until_${p.id}").remove("why_${p.id}").apply()
        lastUsed = p.name
    }

    /** Decide por quanto tempo deixar essa IA de lado, conforme o erro. */
    private fun block(ctx: Context, p: Provider, code: Int, m: String, retryAfter: Long?) {
        val daily = listOf("per day", "perday", "daily", "rpd", "tpd", "free-models-per-day", "quota exceeded for quota metric").any { m.contains(it) }
        val rate = code == 429 || listOf("quota", "rate limit", "rate_limit", "resource_exhausted", "exhausted", "too many requests").any { m.contains(it) }
        val inMsg = Regex("""(?:retry|try again) in ([\d.]+)\s*(ms|s|m)""").find(m)?.let { r ->
            val v = r.groupValues[1].toDoubleOrNull() ?: 0.0
            when (r.groupValues[2]) { "ms" -> v / 1000; "m" -> v * 60; else -> v }.toLong()
        }
        val (secs, why) = when {
            code == 401 || code == 403 || m.contains("api key") || m.contains("invalid key") || m.contains("unauthorized") -> 6 * 3600L to "Chave inválida ou sem permissão"
            code == 402 || m.contains("insufficient") || m.contains("billing") -> 24 * 3600L to "Precisa de crédito/pagamento"
            rate && daily -> 60 * 60L to "Cota do dia acabou (tento de novo a cada hora)"
            rate -> ((retryAfter ?: inMsg ?: 60L) + 5).coerceIn(10, 3600) to "Limite por minuto: pausa curta"
            code == 413 || m.contains("too large") || m.contains("context length") -> 0L to null
            else -> 120L to "Fora do ar agora"
        }
        if (secs > 0) sp(ctx).edit().putLong("until_${p.id}", System.currentTimeMillis() + secs * 1000).putString("why_${p.id}", why).apply()
    }

    /** Pergunta olhando uma imagem (a tela). Usa as IAs do Google que enxergam; null se nenhuma puder agora. */
    suspend fun vision(ctx: Context, prompt: String, jpeg: ByteArray): String? {
        val now = System.currentTimeMillis()
        for (p in order(ctx).filter { it.kind == "gemini" && usable(ctx, it) && sp(ctx).getLong("until_${it.id}", 0) <= now }) {
            for (model in rotate(p.models, sp(ctx).getString("model_${p.id}", null))) {
                try { return Gemini.vision(key(ctx, p), model, prompt, jpeg).also { ok(ctx, p, model) } }
                catch (e: Gemini.GeminiException) {
                    if (e.code == 404 || e.code == 410) continue
                    block(ctx, p, e.code, e.message.orEmpty().lowercase(), null); break
                } catch (_: Exception) { break }
            }
        }
        return null
    }

    /** Teste rápido de uma IA (botão "Testar"). */
    suspend fun test(ctx: Context, p: Provider): String {
        val models = if (p.id == "custom") listOf(Prefs(ctx).customAiModel) else rotate(p.models, sp(ctx).getString("model_${p.id}", null))
        var last: Exception? = null
        for (model in models) {
            try {
                val r = call(ctx, p, model, "Responda só: ok", listOf(ChatMessage(-1, "user", "Diga ok", System.currentTimeMillis()))) {}
                ok(ctx, p, model)
                return "✓ Funcionando ($model): ${r.take(40)}"
            } catch (e: Exception) { last = e }
        }
        val msg = last?.message.orEmpty()
        val code = (last as? OpenAiCompat.ApiException)?.code ?: (last as? Gemini.GeminiException)?.code ?: 0
        block(ctx, p, code, msg.lowercase(), (last as? OpenAiCompat.ApiException)?.retryAfterSec)
        return "✗ " + msg.take(160)
    }
}
