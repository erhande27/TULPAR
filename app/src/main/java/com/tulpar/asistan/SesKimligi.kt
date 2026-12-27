package com.tulpar.asistan

import android.content.SharedPreferences
import org.json.JSONObject
import kotlin.math.sqrt

/** Sahibinin ses izi. Yalnızca sayılar saklanır, ses kaydı tutulmaz. */
object SesKimligi {
    const val ORNEK = 5

    fun vektor(json: JSONObject): DoubleArray? {
        val dizi = json.optJSONArray("spk") ?: return null
        if (json.optInt("spk_frames") < 20) return null
        return DoubleArray(dizi.length()) { dizi.getDouble(it) }
    }

    fun kayitli(ayar: SharedPreferences) = !ayar.getString("sesizi_yaver", "").isNullOrBlank()

    fun kaydet(ayar: SharedPreferences, ornekler: List<DoubleArray>) {
        val birim = ornekler.map { v ->
            val n = sqrt(v.sumOf { it * it })
            DoubleArray(v.size) { v[it] / n }
        }
        val ortalama = DoubleArray(birim[0].size) { i -> birim.sumOf { it[i] } / birim.size }
        ayar.edit().putString("sesizi_yaver", ortalama.joinToString(",")).apply()
    }

    /** 0: aynı ses, büyüdükçe farklı. */
    fun uzaklik(ayar: SharedPreferences, v: DoubleArray): Double {
        val iz = ayar.getString("sesizi_yaver", "")!!.split(",").map { it.toDouble() }
        var carpim = 0.0
        var a = 0.0
        var b = 0.0
        for (i in v.indices) {
            carpim += v[i] * iz[i]
            a += v[i] * v[i]
            b += iz[i] * iz[i]
        }
        return 1 - carpim / (sqrt(a) * sqrt(b))
    }

    fun sinir(ayar: SharedPreferences) = ayar.getFloat("sinir", 0.6f).toDouble()
}
