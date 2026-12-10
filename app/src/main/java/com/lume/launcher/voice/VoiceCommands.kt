package com.lume.launcher.voice

import java.text.Normalizer

/** Comandos falados que a Lume entende na hora, sem precisar perguntar à IA. */
object VoiceCommands {

    fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        .replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        .replace(Regex("^((oi|ei|ola|hey) )?(lume )+"), "")

    private val SEND = Regex("^(pode )?(envia|envie|enviar|manda|mande|mandar)( (a|essa|esta)? ?(mensagem|isso|ai|agora|pra ela|pra ele|para ela|para ele))*( por favor)?$")
    private val SEND_AT_END = Regex("^(.*?)[ ,.!]*\\b(e )?(pode )?(envia|envie|enviar|manda|mande)( (a )?(mensagem|ai|agora))?[.! ]*$", RegexOption.IGNORE_CASE)
    private val ERASE_ALL = setOf("apaga", "apagar", "apague", "apaga tudo", "apague tudo", "limpa", "limpar", "limpe", "apaga a mensagem", "comeca de novo")
    private val ERASE_WORD = setOf("apaga a ultima palavra", "apague a ultima palavra", "apaga ultima palavra", "volta uma palavra", "tira a ultima palavra")
    private val DONE = setOf("pronto", "para", "parar", "pare", "sair", "chega", "cancela", "cancelar", "fechar", "fecha", "obrigado", "obrigada", "para de escrever")

    private val WRITE = Regex(
        """^\s*(?:(?:oi|ei|olá|ola)[\s,]+)?(?:lume[\s,!.]*)*(?:escreva|escreve|escrever|digite|digita|digitar|escreve aí|escreva aí|escreve ai|escreva ai)(?:\s+(?:a|uma)\s+mensagem)?(?:\s+(?:pra|para)\s+(?:ela|ele))?(?:\s+(?:que|assim|o seguinte))?\s*[:,.]?\s*(.*)$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    fun isSend(text: String) = SEND.matches(norm(text))
    fun isEraseAll(text: String) = norm(text) in ERASE_ALL
    fun isEraseWord(text: String) = norm(text) in ERASE_WORD
    fun isDone(text: String) = norm(text) in DONE

    /** "…e envia" no fim da frase: devolve o texto antes do comando. */
    fun textBeforeSend(text: String): String? {
        if (!Regex("(envia|envie|enviar|manda|mande)( (a )?(mensagem|ai|agora))?[.! ]*$").containsMatchIn(norm(text))) return null
        return SEND_AT_END.find(text.trim())?.groupValues?.get(1)?.trim()
    }

    /** "Lume, escreva …": devolve o que vem depois (pode ser vazio), ou null se não for esse comando. */
    fun writeRest(text: String): String? = WRITE.find(text)?.groupValues?.get(1)?.trim()
}
