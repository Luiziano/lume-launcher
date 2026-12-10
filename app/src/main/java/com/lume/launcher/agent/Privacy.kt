package com.lume.launcher.agent

import android.content.Context
import java.text.Normalizer

/**
 * Onde a Lume NUNCA olha nem mexe: bancos, carteiras, pagamentos, investimentos,
 * galeria de fotos, senhas e autenticadores — além dos apps que o usuário bloquear.
 * Vale para ler a tela, para aprender com o uso e para o agente tocar.
 */
object Privacy {

    /** Pacotes conhecidos (Brasil e mundo). */
    private val BANKS = setOf(
        "com.nu.production", "com.itau", "com.itau.iti", "br.com.itau.personnalite", "br.com.bb.android", "br.com.bb.android.ourocard",
        "com.bradesco", "br.com.bradesco.next", "br.com.bradseg.segurosbradesco", "com.santander.app", "br.com.santander.way",
        "br.com.gabba.Caixa", "br.gov.caixa.tem", "br.gov.caixa.fgts.trabalhador", "br.com.caixa.loterias",
        "br.com.intermedium", "com.c6bank.app", "com.picpay", "com.mercadopago.wallet", "br.com.uol.ps.myaccount",
        "br.com.neon", "br.com.original.bank", "com.btg.pactual.banking", "br.com.xp.carteira", "br.com.bancopan.cartoes",
        "br.com.sicoobnet", "br.com.sicredi.app", "br.com.willbank", "br.com.banrisul", "br.com.brb.mobilebanking",
        "br.com.bancobmg", "com.banqi.app", "br.com.digio", "com.agibank", "br.com.realizecfi", "com.pagseguro.pagbank",
        "com.paypal.android.p2pmobile", "com.revolut.revolut", "com.transferwise.android", "com.binance.dev",
        "com.coinbase.android", "br.com.mercadobitcoin", "com.google.android.apps.walletnfcrel", "com.samsung.android.spay",
        "com.samsung.android.samsungpay.gear", "com.mercadolibre.mp", "br.com.ame.digital", "com.recargapay.prod",
        "br.com.rico.mobile", "com.clear.corretora", "br.com.modal.mais", "br.com.nubank.nuinvest",
    )

    private val GALLERY = setOf(
        "com.google.android.apps.photos", "com.sec.android.gallery3d", "com.miui.gallery", "com.android.gallery3d",
        "com.oneplus.gallery", "com.coloros.gallery3d", "com.oppo.gallery3d", "com.vivo.gallery", "com.huawei.photos",
        "com.motorola.gallery", "com.google.android.apps.photosgo", "com.realme.gallery", "com.asus.gallery",
        "com.sonyericsson.album", "com.lge.gallery", "com.transsion.gallery", "com.hihonor.photos",
    )

    private val SECRETS = setOf(
        "com.google.android.apps.authenticator2", "com.azure.authenticator", "com.authy.authy", "com.x8bit.bitwarden",
        "com.lastpass.lpandroid", "com.onepassword.android", "keepass2android.keepass2android", "com.dashlane",
        "com.google.android.gms.auth", "br.gov.meugovbr", "br.gov.serpro.lince",
    )

    private val WORDS = listOf(
        "banco", "bank", "banking", "carteira", "wallet", "pagamento", "pagbank", "pay", "pix", "cartao", "cartoes", "credito",
        "invest", "corretora", "cripto", "crypto", "bitcoin", "galeria", "gallery", "fotos", "photos", "album",
        "senha", "senhas", "password", "authenticator", "autenticador", "cofre", "vault",
    )

    private val PREFIX = setOf("banco", "banking", "invest", "credito", "cartao", "cripto", "crypto", "carteira", "autenticador", "authenticator", "pagamento")

    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

    /** Por que esse app é proibido (ou null se pode). */
    fun reason(ctx: Context, pkg: String?): String? {
        if (pkg.isNullOrBlank()) return null
        if (pkg in BANKS) return "banco"
        if (pkg in GALLERY) return "galeria"
        if (pkg in SECRETS) return "senhas"
        if (pkg in com.lume.launcher.data.Prefs(ctx).blockedApps) return "bloqueado por você"
        val tokens = pkg.lowercase().split('.', '_')
        if (tokens.any { it.contains("bank") || it.contains("banco") || it.contains("wallet") || it.contains("gallery") || it == "pay" || it.endsWith("pay") || it.startsWith("pay") }) return "banco"
        val label = label(ctx, pkg) ?: return null
        val words = norm(label).split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        val hit = WORDS.firstOrNull { w -> words.any { it == w || (w in PREFIX && it.startsWith(w)) } } ?: return null
        return when (hit) { "galeria", "gallery", "fotos", "photos", "album" -> "galeria"; "senha", "senhas", "password", "authenticator", "autenticador", "cofre", "vault" -> "senhas"; else -> "banco" }
    }

    fun isBlocked(ctx: Context, pkg: String?) = reason(ctx, pkg) != null

    /** Sempre bloqueado (não dá para liberar): bancos, galeria e senhas. */
    fun isLocked(ctx: Context, pkg: String) = reason(ctx, pkg).let { it != null && it != "bloqueado por você" }

    private val labels = HashMap<String, String?>()
    private fun label(ctx: Context, pkg: String): String? = synchronized(labels) {
        labels.getOrPut(pkg) {
            runCatching { val pm = ctx.packageManager; pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
        }
    }

    /** Apps do sistema que só aparecem por cima (teclado, barra de status): não são "o app". */
    fun isChrome(pkg: String?) = pkg == null || pkg == "com.android.systemui" || pkg.contains("inputmethod") || pkg.contains("keyboard") ||
        pkg == "com.google.android.inputmethod.latin" || pkg == "com.samsung.android.honeyboard" || pkg == "com.touchtype.swiftkey"
}
