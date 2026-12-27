package com.tulpar.asistan

import java.math.BigDecimal
import java.math.MathContext

/** İki sayılı işlemler telefonda anında yapılır. */
object Hesap {
    private val kalip = Regex("(-?\\d+(?:[.,]\\d+)?) ?(x|×|\\*|çarpı|kere|\\+|artı|-|eksi|/|÷|bölü) ?(\\d+(?:[.,]\\d+)?)")

    fun coz(soz: String): String? {
        val s = soz.replace(Regex("kaç eder|kaç yapar|kaçtır|kaç|eder|yapar|nedir|hesapla|[?=]"), "").trim()
        val m = kalip.matchEntire(s) ?: return null
        val a = m.groupValues[1].replace(',', '.').toBigDecimal()
        val b = m.groupValues[3].replace(',', '.').toBigDecimal()
        val sonuc = when (m.groupValues[2]) {
            "+", "artı" -> a + b
            "-", "eksi" -> a - b
            "/", "÷", "bölü" -> {
                if (b.compareTo(BigDecimal.ZERO) == 0) return "Sıfıra bölünmez."
                a.divide(b, MathContext(8))
            }
            else -> a * b
        }
        return sonuc.stripTrailingZeros().toPlainString().replace('.', ',')
    }
}
