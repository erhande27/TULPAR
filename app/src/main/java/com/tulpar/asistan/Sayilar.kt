package com.tulpar.asistan

/** İnternetsiz model sayıları yazıyla verir: "on beş dakika" -> "15 dakika". */
object Sayilar {
    private val birler = listOf("bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz")
    private val onlar = listOf("on", "yirmi", "otuz", "kırk", "elli")

    fun cevir(metin: String): String {
        val cikti = mutableListOf<String>()
        var onluk = 0
        for (k in metin.replace("yarım saat", "30 dakika").split(" ")) {
            val o = onlar.indexOf(k)
            val b = birler.indexOf(k)
            if (o >= 0) {
                if (onluk > 0) cikti.add("$onluk")
                onluk = (o + 1) * 10
            } else if (b >= 0) {
                cikti.add("${onluk + b + 1}")
                onluk = 0
            } else {
                if (onluk > 0) cikti.add("$onluk")
                onluk = 0
                cikti.add(k)
            }
        }
        if (onluk > 0) cikti.add("$onluk")
        return cikti.joinToString(" ")
    }
}
