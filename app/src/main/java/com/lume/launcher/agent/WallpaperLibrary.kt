package com.lume.launcher.agent

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.view.WindowManager
import com.lume.launcher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer

/**
 * Biblioteca de papéis de parede: ficam na pasta wallpapers/ do repositório no GitHub.
 * Para adicionar um novo é só colocar a imagem lá e uma linha no index.json, sem precisar atualizar o app.
 */
object WallpaperLibrary {
    data class Item(
        val id: String,
        val title: String,
        val category: String,
        val subtitle: String,
        val image: String,
        val thumb: String,
    )

    data class Catalog(val categories: List<String>, val items: List<Item>)

    private val BASE = "https://raw.githubusercontent.com/${BuildConfig.GITHUB_REPO}/main/wallpapers/"

    fun url(path: String) = if (path.startsWith("http")) path else BASE + path

    suspend fun load(ctx: Context): Catalog = withContext(Dispatchers.IO) {
        val cache = File(ctx.filesDir, "wallpapers-index.json")
        val text = runCatching { get(BASE + "index.json?t=" + System.currentTimeMillis() / 600_000).decodeToString() }
            .onSuccess { cache.writeText(it) }
            .getOrElse { if (cache.exists()) cache.readText() else throw it }
        parse(text)
    }

    private fun parse(text: String): Catalog {
        val o = JSONObject(text)
        val arr = o.getJSONArray("wallpapers")
        val items = (0 until arr.length()).map { i ->
            val w = arr.getJSONObject(i)
            Item(
                id = w.getString("id"),
                title = w.optString("title", w.getString("id")),
                category = w.optString("category", "Outros"),
                subtitle = w.optString("subtitle"),
                image = w.getString("image"),
                thumb = w.optString("thumb", w.getString("image")),
            )
        }
        val cats = o.optJSONArray("categories")?.let { c -> (0 until c.length()).map { c.getString(it) } }
            ?: items.map { it.category }.distinct()
        return Catalog(cats, items)
    }

    fun find(items: List<Item>, name: String): Item? {
        val n = norm(name)
        if (n.isBlank()) return null
        return items.firstOrNull { it.id == n || norm(it.title) == n } ?: items.firstOrNull { norm(it.title).contains(n) || it.id.contains(n) }
    }

    /** Baixa a imagem, recorta no formato da tela e aplica. */
    suspend fun apply(ctx: Context, item: Item, home: Boolean, lock: Boolean) = withContext(Dispatchers.IO) {
        val bytes = get(url(item.image))
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("Imagem inválida")
        val (w, h) = screenSize(ctx)
        val out = centerCrop(src, w, h)
        val flags = (if (home) WallpaperManager.FLAG_SYSTEM else 0) or (if (lock) WallpaperManager.FLAG_LOCK else 0)
        WallpaperManager.getInstance(ctx).setBitmap(out, null, true, flags)
    }

    private fun screenSize(ctx: Context): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= 30) {
            val b = ctx.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            return b.width() to b.height()
        }
        val dm = ctx.resources.displayMetrics
        return dm.widthPixels to dm.heightPixels
    }

    private fun centerCrop(src: Bitmap, w: Int, h: Int): Bitmap {
        val scale = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
        val cw = (w / scale).toInt().coerceAtMost(src.width)
        val ch = (h / scale).toInt().coerceAtMost(src.height)
        val left = (src.width - cw) / 2
        val top = (src.height - ch) / 2
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, Rect(left, top, left + cw, top + ch), Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun get(u: String): ByteArray {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        try {
            if (c.responseCode !in 200..299) error("Erro ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    private fun norm(s: String) = Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").replace(" ", "_")
}
