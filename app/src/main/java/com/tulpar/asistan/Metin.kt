package com.tulpar.asistan

import java.util.Locale

/** Sesli okumada harf harf okunmaya yol açan yazımları düzeltir. */
object Metin {
    private val tr = Locale("tr", "TR")

    fun temizle(metin: String): String = metin
        .replace(Regex("【[^】]*】|\\[V\\]"), "")
        .replace(Regex("\\[([^\\]]*)\\]\\(https?://[^)]*\\)"), "$1")
        .replace(Regex("https?://\\S+"), "")
        .replace(Regex("[*_#`>|~]"), "")
        // "b i l m i y o r u m" -> "bilmiyorum"
        .replace(Regex("(?<!\\p{L})(?:\\p{L} ){3,}\\p{L}(?!\\p{L})")) { it.value.replace(" ", "") }
        // Tamamı büyük uzun kelimeler kısaltma sanılmasın.
        .replace(Regex("\\p{Lu}{5,}")) { it.value.lowercase(tr) }
        .trim()
}
