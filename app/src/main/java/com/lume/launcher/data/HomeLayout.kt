package com.lume.launcher.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Widgets que podem ir na tela inicial. span: 1 = meia largura, 2 = largura inteira. */
enum class WidgetType(
    val id: String, val title: String, val desc: String, val emoji: String, val span: Int,
    val variants: List<String> = emptyList(),
) {
    CLOCK("relogio", "Relógio", "Hora grande com a data", "🕐", 2, listOf("Fino", "Negrito", "Com segundos", "Analógico")),
    STATUS("status", "Barra de status", "Hora, bateria, Wi-Fi e sinal numa linha", "📶", 2, listOf("Só ícones", "Com textos")),
    BATTERY("bateria", "Bateria", "Carga e se está carregando", "🔋", 1, listOf("Anel", "Barra", "Número grande")),
    WIFI("wifi", "Wi-Fi", "Se está conectado e a força do sinal", "📡", 1),
    SIGNAL("sinal", "Sinal do celular", "Operadora e barrinhas de sinal", "📱", 1),
    DATE("data", "Data", "Dia da semana e data", "📅", 1, listOf("Calendário", "Texto")),
    GREETING("saudacao", "Saudação", "Bom dia, boa tarde ou boa noite", "☀️", 1),
    SCREEN_TIME("tempo", "Tempo de tela", "Quanto você usou o celular hoje", "⏳", 1),
    ROUTINE("rotina", "Próxima rotina", "O próximo horário da sua rotina", "🗓️", 2),
    ASK("lume", "Pergunte à Lume", "Caixa para falar ou escrever para a Lume", "✨", 2),
    FAVORITES("favoritos", "Apps favoritos", "Seus apps preferidos a um toque", "⭐", 2),
    STORAGE("armazenamento", "Armazenamento", "Espaço usado no celular", "💾", 1),
    ALARM("alarme", "Próximo alarme", "Quando o despertador vai tocar", "⏰", 1),
    TORCH("lanterna", "Lanterna", "Liga e desliga a lanterna", "🔦", 1),
    NOTE("nota", "Nota rápida", "Um lembrete escrito por você", "📝", 2),
    SPACER("espaco", "Espaço vazio", "Para separar os widgets", "⬜", 2),
    ANDROID("android", "Widget de outro app", "Widgets dos apps instalados", "🧩", 2);

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } }
}

/** Um widget colocado na tela. height: 0 = baixo, 1 = normal, 2 = alto. */
data class HomeItem(
    val type: WidgetType,
    val span: Int = type.span,
    val height: Int = 1,
    val variant: Int = 0,
    /** Só para widgets de outros apps (AppWidget). */
    val widgetId: Int = -1,
    /** Texto da nota rápida. */
    val text: String = "",
    val id: String = UUID.randomUUID().toString(),
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("type", type.id).put("span", span).put("height", height)
        .put("variant", variant).put("widgetId", widgetId).put("text", text)

    companion object {
        fun fromJson(j: JSONObject): HomeItem? {
            val t = WidgetType.of(j.optString("type")) ?: return null
            return HomeItem(
                type = t, span = j.optInt("span", t.span).coerceIn(1, 2), height = j.optInt("height", 1).coerceIn(0, 2),
                variant = j.optInt("variant", 0), widgetId = j.optInt("widgetId", -1), text = j.optString("text", ""),
                id = j.optString("id").ifBlank { UUID.randomUUID().toString() },
            )
        }
    }
}

/**
 * Como a pessoa montou a tela inicial.
 * style: "vidro", "solido", "contorno" ou "nada"; corners: 0 retos, 1 arredondados, 2 bem redondos;
 * position: "topo", "centro" ou "baixo"; accent: índice da cor de destaque.
 */
data class HomeLayout(
    val items: List<HomeItem>,
    val style: String = "vidro",
    val corners: Int = 1,
    val position: String = "centro",
    val hideStatusBar: Boolean = false,
    val showHint: Boolean = true,
    val accent: Int = 0,
    val gap: Int = 1,
) {
    fun toJson(): String = JSONObject()
        .put("items", JSONArray().apply { items.forEach { put(it.toJson()) } })
        .put("style", style).put("corners", corners).put("position", position).put("hideStatusBar", hideStatusBar)
        .put("showHint", showHint).put("accent", accent).put("gap", gap)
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
                    corners = j.optInt("corners", 1).coerceIn(0, 2),
                    position = j.optString("position", "centro"),
                    hideStatusBar = j.optBoolean("hideStatusBar", false),
                    showHint = j.optBoolean("showHint", true),
                    accent = j.optInt("accent", 0),
                    gap = j.optInt("gap", 1).coerceIn(0, 2),
                )
            }.getOrDefault(DEFAULT)
        }
    }
}
