package com.tulpar.asistan

/** Küçük model "Tulpar"ı tam yazamayabilir; iki harflik farka kadar kabul edilir. */
object UyandirmaSozu {
    fun gecti(soz: String): Boolean {
        val k = soz.split(" ").filter { it.isNotBlank() }
        val adaylar = k + k.zipWithNext { a, b -> a + b }
        return adaylar.any { it.length in 5..8 && fark(it, "tulpar") <= 2 }
    }

    private fun fark(a: String, b: String): Int {
        var onceki = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val simdi = IntArray(b.length + 1)
            simdi[0] = i
            for (j in 1..b.length) {
                val bedel = if (a[i - 1] == b[j - 1]) 0 else 1
                simdi[j] = minOf(simdi[j - 1] + 1, onceki[j] + 1, onceki[j - 1] + bedel)
            }
            onceki = simdi
        }
        return onceki[b.length]
    }
}
