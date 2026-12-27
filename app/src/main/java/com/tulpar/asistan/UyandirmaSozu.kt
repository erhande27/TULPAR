package com.tulpar.asistan

/** Uyandırma kelimesi "Yaver". */
object UyandirmaSozu {
    /**
     * Küçük model yalnızca bu sözleri arar; benzer kelimeler de listede ki
     * "yaver" sanılmasın. Listede olmayan her şey [unk] olur.
     */
    const val SOZLUK = "[\"hey yaver\", \"yaver\", \"yavaş\", \"yarın\", \"yer\", \"var\", \"hey\", \"[unk]\"]"

    fun gecti(soz: String) = soz.split(" ").contains("yaver")
}
