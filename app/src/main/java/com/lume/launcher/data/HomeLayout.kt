package com.lume.launcher.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Widgets que podem ir na tela inicial. A tela é uma grade de 4 colunas:
 * span é quantas colunas o widget ocupa por padrão; widths diz quais larguras ele aceita.
 * sized = a pessoa pode escolher a altura.
 */
enum class WidgetType(
    val id: String, val title: String, val desc: String, val emoji: String, val span: Int,
    val variants: List<String> = emptyList(),
    val widths: IntRange = 1..4,
    val sized: Boolean = true,
) {
    CLOCK("relogio", "Relógio", "Hora grande com a data", "🕐", 4, listOf("Fino", "Negrito", "Com segundos", "Analógico", "Empilhado", "Minimalista")),
    STATUS("status", "Barra de status", "Hora, bateria, Wi-Fi e sinal numa linha", "📶", 4, listOf("Só ícones", "Com textos", "Pílulas"), 3..4, false),
    BATTERY("bateria", "Bateria", "Carga e se está carregando", "🔋", 2, listOf("Anel", "Barra", "Número", "Líquido", "Pontos")),
    WIFI("wifi", "Wi-Fi", "Se está conectado e a força do sinal", "📡", 2, listOf("Padrão", "Centralizado", "Detalhado")),
    SIGNAL("sinal", "Sinal do celular", "Operadora e barrinhas de sinal", "📱", 2, listOf("Padrão", "Centralizado")),
    DATE("data", "Data", "Dia da semana, data ou o mês inteiro", "📅", 2, listOf("Calendário", "Texto", "Mês", "Folhinha")),
    GREETING("saudacao", "Saudação", "Bom dia, boa tarde ou boa noite", "☀️", 2, listOf("Simples", "Céu")),
    SCREEN_TIME("tempo", "Tempo de tela", "Quanto você usou o celular hoje", "⏳", 2, listOf("Barras", "Número")),
    ROUTINE("rotina", "Próxima rotina", "O próximo horário da sua rotina", "🗓️", 4, widths = 3..4, sized = false),
    ASK("lume", "Pergunte à Lume", "Caixa para falar ou escrever para a Lume", "✨", 4, widths = 2..4, sized = false),
    FAVORITES("favoritos", "Apps favoritos", "Seus apps preferidos a um toque", "⭐", 4, listOf("Linha", "Grade", "Dock"), 2..4, false),
    STORAGE("armazenamento", "Armazenamento", "Espaço usado no celular", "💾", 2, listOf("Barra", "Anel")),
    ALARM("alarme", "Próximo alarme", "Quando o despertador vai tocar", "⏰", 2),
    TORCH("lanterna", "Lanterna", "Liga e desliga a lanterna", "🔦", 1, listOf("Padrão", "Botão")),
    NOTE("nota", "Nota rápida", "Um lembrete escrito por você", "📝", 4, listOf("Simples", "Post-it"), 2..4),
    SPACER("espaco", "Espaço vazio", "Deixa um buraco para posicionar os outros", "⬜", 2),
    ANDROID("android", "Widget de outro app", "Widgets dos apps instalados", "🧩", 4, widths = 2..4);

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } }
}

/** Visuais dos widgets (fundo). */
val HomeSkins = listOf(
    "vidro" to "Vidro", "solido" to "Sólido", "contorno" to "Contorno", "nada" to "Sem fundo",
    "gradiente" to "Gradiente", "aurora" to "Aurora", "neon" to "Neon", "cor" to "Colorido",
    "claro" to "Claro", "amoled" to "Preto",
)

/**
 * Um widget colocado na tela. span: colunas (1 a 4); height: 0 pequeno … 3 enorme.
 * skin/tint vazios = segue a aparência da tela.
 */
data class HomeItem(
    val type: WidgetType,
    val span: Int = type.span,
    val height: Int = 1,
    val variant: Int = 0,
    /** Só para widgets de outros apps (AppWidget). */
    val widgetId: Int = -1,
    /** Texto da nota rápida. */
    val text: String = "",
    val skin: String = "",
    val tint: Int = -1,
    val id: String = UUID.randomUUID().toString(),
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("type", type.id).put("cols", span).put("height", height)
        .put("variant", variant).put("widgetId", widgetId).put("text", text).put("skin", skin).put("tint", tint)

    companion object {
        fun fromJson(j: JSONObject): HomeItem? {
            val t = WidgetType.of(j.optString("type")) ?: return null
            // Versão antiga tinha 2 colunas ("span" 1 ou 2); agora são 4.
            val cols = if (j.has("cols")) j.optInt("cols", t.span) else j.optInt("span", t.span / 2) * 2
            return HomeItem(
                type = t, span = cols.coerceIn(t.widths.first, t.widths.last), height = j.optInt("height", 1).coerceIn(0, 3),
                variant = j.optInt("variant", 0), widgetId = j.optInt("widgetId", -1), text = j.optString("text", ""),
                skin = j.optString("skin", ""), tint = j.optInt("tint", -1),
                id = j.optString("id").ifBlank { UUID.randomUUID().toString() },
            )
        }
    }
}

/**
 * Como a pessoa montou a tela inicial.
 * style: visual padrão dos widgets (HomeSkins); corners: 0 retos … 3 bem redondos;
 * position: "topo", "centro" ou "baixo"; align: linhas incompletas "inicio", "centro" ou "fim".
 */
data class HomeLayout(
    val items: List<HomeItem>,
    val style: String = "vidro",
    val corners: Int = 2,
    val position: String = "centro",
    val hideStatusBar: Boolean = false,
    val showHint: Boolean = true,
    val accent: Int = 0,
    val gap: Int = 1,
    val align: String = "inicio",
    /** Encaixa widgets pequenos nos buracos das linhas de cima. */
    val dense: Boolean = true,
) {
    fun toJson(): String = JSONObject()
        .put("items", JSONArray().apply { items.forEach { put(it.toJson()) } })
        .put("style", style).put("corners2", corners).put("position", position).put("hideStatusBar", hideStatusBar)
        .put("showHint", showHint).put("accent", accent).put("gap", gap).put("align", align).put("dense", dense)
        .toString()

    companion object {
        val DEFAULT = HomeLayout(
            items = listOf(
                HomeItem(WidgetType.CLOCK),
                HomeItem(WidgetType.GREETING),
                HomeItem(WidgetType.SCREEN_TIME),
                HomeItem(WidgetType.ROUTINE),
                HomeItem(WidgetType.ASK),
            )
        )

        fun fromJson(s: String?): HomeLayout {
            if (s.isNullOrBlank()) return DEFAULT
            return runCatching {
                val j = JSONObject(s)
                val arr = j.optJSONArray("items") ?: JSONArray()
                HomeLayout(
                    items = (0 until arr.length()).mapNotNull { HomeItem.fromJson(arr.getJSONObject(it)) },
                    style = j.optString("style", "vidro"),
                    // Antes eram 3 opções de canto (0..2); agora 4.
                    corners = if (j.has("corners2")) j.optInt("corners2", 2).coerceIn(0, 3) else (j.optInt("corners", 1) + 1).coerceIn(0, 3),
                    position = j.optString("position", "centro"),
                    hideStatusBar = j.optBoolean("hideStatusBar", false),
                    showHint = j.optBoolean("showHint", true),
                    accent = j.optInt("accent", 0),
                    gap = j.optInt("gap", 1).coerceIn(0, 2),
                    align = j.optString("align", "inicio"),
                    dense = j.optBoolean("dense", true),
                )
            }.getOrDefault(DEFAULT)
        }
    }
}
