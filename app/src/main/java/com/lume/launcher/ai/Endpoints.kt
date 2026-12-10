package com.lume.launcher.ai

import android.content.Context
import com.lume.launcher.BuildConfig
import java.net.HttpURLConnection
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Para onde a Lume manda as perguntas.
 *
 * As chaves das IAs NÃO ficam no APK: ficam guardadas no "porteiro" da Lume (um Worker na
 * Cloudflare do dono). O app só fala com o porteiro, que confere a assinatura do pedido,
 * limita quantos pedidos cada celular faz e só então coloca a chave verdadeira e repassa à IA.
 * Se alguém abrir o APK, não acha chave nenhuma — e o porteiro pode ser trocado/desligado.
 *
 * Quem colar a própria chave em Configurações continua falando direto com a IA.
 */
object Endpoints {

    /** Marca usada no lugar da chave quando o pedido vai pelo porteiro. */
    const val PROXY = "\u0000lume-proxy"

    private val proxyUrl = BuildConfig.LUME_PROXY_URL.trimEnd('/')
    val hasProxy get() = proxyUrl.isNotBlank() && BuildConfig.LUME_APP_TOKEN_X.isNotBlank()

    @Volatile private var device = ""

    fun init(ctx: Context) {
        if (device.isNotEmpty()) return
        val sp = ctx.getSharedPreferences("lume_ai", Context.MODE_PRIVATE)
        device = sp.getString("device", null) ?: UUID.randomUUID().toString().also { sp.edit().putString("device", it).apply() }
    }

    /** A chave da pessoa (se ela colou uma) ou o porteiro. */
    fun keyOr(own: String) = own.ifBlank { if (hasProxy) PROXY else "" }

    fun gemini(key: String) = if (key == PROXY) "$proxyUrl/p/gemini" else "https://generativelanguage.googleapis.com"

    /** Endereço "formato OpenAI" de uma IA pelo porteiro. */
    fun route(route: String) = "$proxyUrl/p/$route"

    /** Coloca a autorização no pedido: a chave da pessoa, ou a assinatura do app para o porteiro. */
    fun auth(conn: HttpURLConnection, key: String, bearer: Boolean) {
        if (key != PROXY) {
            if (bearer) conn.setRequestProperty("Authorization", "Bearer $key") else conn.setRequestProperty("x-goog-api-key", key)
            return
        }
        val ts = (System.currentTimeMillis() / 1000).toString()
        val path = conn.url.path
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(token(), "HmacSHA256")) }
        val sig = mac.doFinal("$ts\n$path\n$device".toByteArray()).joinToString("") { "%02x".format(it) }
        conn.setRequestProperty("X-Lume-Ts", ts)
        conn.setRequestProperty("X-Lume-Device", device)
        conn.setRequestProperty("X-Lume-Sig", sig)
        conn.setRequestProperty("X-Lume-Version", BuildConfig.VERSION_NAME)
    }

    // O segredo do app vem embaralhado no APK (não aparece como texto). Mesmo que alguém o
    // desembaralhe, ele só abre o porteiro — que tem limite por celular e pode ser trocado.
    private val SALT = intArrayOf(0x4c, 0x75, 0x6d, 0x65, 0x2a, 0x9e, 0x13, 0x77, 0xc4, 0x58, 0x21, 0xb6, 0x0f, 0xe3, 0x5a, 0x91)

    private fun token(): ByteArray {
        val hex = BuildConfig.LUME_APP_TOKEN_X
        return ByteArray(hex.length / 2) { i -> (hex.substring(i * 2, i * 2 + 2).toInt(16) xor SALT[i % SALT.size]).toByte() }
    }
}
