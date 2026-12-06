package com.lume.launcher.agent

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import java.text.Normalizer

/**
 * Papéis de parede da Lume, desenhados no próprio celular (sem baixar nada).
 * Novos temas entram nesta lista; a IA e as Configurações enxergam todos automaticamente.
 */
object Wallpapers {
    data class Theme(val id: String, val name: String, val top: Int, val bottom: Int, val glow: Int)

    val all = listOf(
        Theme("aurora", "Aurora", 0xFF0B1E3F.toInt(), 0xFF0E5E5A.toInt(), 0xFF5EF2C2.toInt()),
        Theme("oceano", "Oceano", 0xFF021B3A.toInt(), 0xFF0A6FB5.toInt(), 0xFF7CD3FF.toInt()),
        Theme("por_do_sol", "Pôr do sol", 0xFF2B1055.toInt(), 0xFFFF7A59.toInt(), 0xFFFFC371.toInt()),
        Theme("floresta", "Floresta", 0xFF0B2014.toInt(), 0xFF2F6B3A.toInt(), 0xFFA8E06A.toInt()),
        Theme("lavanda", "Lavanda", 0xFF2A1B4D.toInt(), 0xFF9C7BD9.toInt(), 0xFFF3C4FF.toInt()),
        Theme("noite", "Noite", 0xFF05060D.toInt(), 0xFF1B2140.toInt(), 0xFF4A5BD6.toInt()),
        Theme("areia", "Areia", 0xFFE9D8C2.toInt(), 0xFFC79A6B.toInt(), 0xFFFFF4E0.toInt()),
        Theme("grafite", "Grafite", 0xFF111214.toInt(), 0xFF3A3D44.toInt(), 0xFF8E939E.toInt()),
    )

    fun names() = all.joinToString(", ") { it.id }

    fun find(name: String): Theme? {
        val n = norm(name)
        return all.firstOrNull { it.id == n || norm(it.name) == n } ?: all.firstOrNull { norm(it.name).contains(n) || it.id.contains(n) }
    }

    fun render(w: Int, h: Int, t: Theme): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, w * 0.3f, h.toFloat(), t.top, t.bottom, Shader.TileMode.CLAMP)
        })
        val glow = (t.glow and 0x00FFFFFF) or (0x66 shl 24)
        c.drawCircle(w * 0.78f, h * 0.28f, w * 0.9f, Paint().apply {
            shader = RadialGradient(w * 0.78f, h * 0.28f, w * 0.9f, glow, 0, Shader.TileMode.CLAMP)
        })
        return bmp
    }

    fun apply(ctx: Context, t: Theme, home: Boolean, lock: Boolean) {
        val wm = WallpaperManager.getInstance(ctx)
        val dm = ctx.resources.displayMetrics
        val bmp = render(dm.widthPixels, dm.heightPixels, t)
        val flags = (if (home) WallpaperManager.FLAG_SYSTEM else 0) or (if (lock) WallpaperManager.FLAG_LOCK else 0)
        wm.setBitmap(bmp, null, true, flags)
    }

    private fun norm(s: String) = Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").replace(" ", "_")
}
