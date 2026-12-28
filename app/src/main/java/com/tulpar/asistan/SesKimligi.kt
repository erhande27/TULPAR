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

    /** Örneklerin hepsi saklanır; otomatik sınır kendi sesindeki doğal farka göre belirlenir. */
    fun kaydet(ayar: SharedPreferences, ornekler: List<DoubleArray>) {
        val enBuyuk = ornekler.indices.maxOf { i ->
            ornekler.indices.filter { it != i }.minOfOrNull { fark(ornekler[i], ornekler[it]) } ?: 0.0
        }
        ayar.edit()
            .putString("sesizi_yaver", ornekler.joinToString(";") { it.joinToString(",") })
            .putFloat("sinir_oto", (enBuyuk + 0.15).coerceIn(0.55, 0.8).toFloat())
            .remove("sinir")
            .apply()
    }

    private fun fark(x: DoubleArray, y: DoubleArray): Double {
        var carpim = 0.0
        var a = 0.0
        var b = 0.0
        for (i in x.indices) {
            carpim += x[i] * y[i]
            a += x[i] * x[i]
            b += y[i] * y[i]
        }
        return 1 - carpim / (sqrt(a) * sqrt(b))
    }

    /** En yakın örneğe uzaklık. 0: aynı ses, büyüdükçe farklı. */
    fun uzaklik(ayar: SharedPreferences, v: DoubleArray): Double =
        ayar.getString("sesizi_yaver", "")!!.split(";")
            .minOf { iz -> fark(v, iz.split(",").map { it.toDouble() }.toDoubleArray()) }

    fun sinir(ayar: SharedPreferences) =
        ayar.getFloat("sinir", ayar.getFloat("sinir_oto", 0.65f)).toDouble()
}
