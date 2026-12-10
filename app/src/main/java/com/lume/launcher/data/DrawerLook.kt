package com.lume.launcher.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Jeitos de mostrar a lista de apps (a gaveta que abre deslizando para cima). */
enum class DrawerStyle(val id: String, val title: String, val desc: String) {
    LIST("lista", "Essential List", "Lista vertical, limpa e rápida, com letras do lado para pular"),
    GRID("grade", "Essential Grid", "Grade tradicional de ícones, com 3, 4 ou 5 colunas"),
    FLOW("flow", "Essential Flow", "Apps recentes e categorias em cartões, com animações"),
    CARDS("cartoes", "Cartões", "Cada app num cartão, com o tempo de uso de hoje ao lado"),
    DETAILED("detalhada", "Detalhada", "Nome, categoria e quando você abriu cada app por último"),
    START("iniciar", "Menu Iniciar", "Fixados no topo e todos os apps embaixo, como no computador"),
    CATEGORIES("categorias", "Categorias", "Lista de categorias; toque numa para ver os apps dela"),
    BLOCKS("blocos", "Blocos grandes", "Botões grandes e coloridos, 2 por linha, fáceis de tocar"),
    FOLDERS("pastas", "Pastas", "Apps guardados em pastas por categoria");

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } ?: LIST }
}

/** Personalização da lista de apps. Tamanho e espaçamento: 0 = pequeno/compacto, 1 = médio/normal, 2 = grande/arejado. */
data class DrawerLook(
    val style: DrawerStyle = DrawerStyle.LIST,
    val columns: Int = 4,
    val iconSize: Int = 1,
    val spacing: Int = 1,
    val showNames: Boolean = true,
    val listIcons: Boolean = true,
    /** Lista em cartões arredondados por letra (estilo iPhone). */
    val listCards: Boolean = false,
    /** Abas de categoria no topo da grade. */
    val tabs: Boolean = false,
    /** Letras da lateral em curva, crescendo perto do dedo. */
    val curve: Boolean = false,
    /** "az" ou "uso" (mais usados primeiro). */
    val sort: String = "az",
    /** "nenhum", "letra" ou "categoria". */
    val group: String = "letra",
    /** "auto" (segue o celular), "claro" ou "escuro". */
    val theme: String = "auto",
) {
    fun toJson(): String = JSONObject()
        .put("style", style.id).put("columns", columns).put("iconSize", iconSize).put("spacing", spacing)
        .put("showNames", showNames).put("listIcons", listIcons).put("listCards", listCards).put("tabs", tabs).put("curve", curve).put("sort", sort).put("group", group).put("theme", theme)
        .toString()

    companion object {
        fun fromJson(s: String?): DrawerLook = runCatching {
            val j = JSONObject(s ?: "{}")
            DrawerLook(
                style = DrawerStyle.of(j.optString("style")),
                columns = j.optInt("columns", 4).coerceIn(3, 5),
                iconSize = j.optInt("iconSize", 1).coerceIn(0, 2),
                spacing = j.optInt("spacing", 1).coerceIn(0, 2),
                showNames = j.optBoolean("showNames", true),
                listIcons = j.optBoolean("listIcons", true),
                listCards = j.optBoolean("listCards", false),
                tabs = j.optBoolean("tabs", false),
                curve = j.optBoolean("curve", false),
                sort = j.optString("sort", "az").takeIf { it in setOf("az", "uso") } ?: "az",
                group = j.optString("group", "letra").takeIf { it in setOf("nenhum", "letra", "categoria") } ?: "letra",
                theme = j.optString("theme", "auto").takeIf { it in setOf("auto", "claro", "escuro") } ?: "auto",
            )
        }.getOrDefault(DrawerLook())
    }
}

/** Quantas vezes e quando cada app foi aberto pela Lume (para "mais usados" e "recentes"). Fica só no celular. */
data class LaunchStat(val count: Int, val last: Long)

object LaunchStats {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("lume", Context.MODE_PRIVATE)

    fun load(ctx: Context): Map<String, LaunchStat> = runCatching {
        val j = JSONObject(sp(ctx).getString("launch_stats", "{}")!!)
        j.keys().asSequence().associateWith { k -> j.getJSONArray(k).let { LaunchStat(it.getInt(0), it.getLong(1)) } }
    }.getOrDefault(emptyMap())

    fun record(ctx: Context, key: String): Map<String, LaunchStat> {
        val m = load(ctx).toMutableMap()
        m[key] = LaunchStat((m[key]?.count ?: 0) + 1, System.currentTimeMillis())
        // Guarda no máximo 300 apps (os mais recentes).
        val keep = m.entries.sortedByDescending { it.value.last }.take(300)
        val j = JSONObject()
        keep.forEach { (k, v) -> j.put(k, JSONArray().put(v.count).put(v.last)) }
        sp(ctx).edit().putString("launch_stats", j.toString()).apply()
        return keep.associate { it.key to it.value }
    }
}
