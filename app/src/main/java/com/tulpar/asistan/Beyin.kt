package com.tulpar.asistan

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Sırayla yapay zekâları dener; kotası biten ya da hata veren atlanır. */
class Beyin(private val geminiKey: String, private val groqKey: String) {

    private val kural = "Adın Tulpar. Türkçe, kısa ve net cevap ver. " +
        "Emin olmadığın ya da bilmediğin konuda uydurma, 'bilmiyorum' de."

    fun sor(soru: String): String {
        val denemeler = mutableListOf<() -> String>()
        if (geminiKey.isNotBlank()) denemeler.add { gemini(soru) }
        if (groqKey.isNotBlank()) denemeler.add { groq(soru) }
        if (denemeler.isEmpty()) return "Önce en az bir API anahtarı girmelisin."
        var hata = ""
        for (dene in denemeler) {
            try {
                return dene()
            } catch (e: Exception) {
                hata = e.message ?: "bilinmeyen hata"
            }
        }
        return "Şu an hiçbir yapay zekâya ulaşamadım. $hata"
    }

    private fun gemini(soru: String): String {
        fun metin(t: String) = JSONObject().put("parts", JSONArray().put(JSONObject().put("text", t)))
        val govde = JSONObject()
            .put("systemInstruction", metin(kural))
            .put("contents", JSONArray().put(metin(soru).put("role", "user")))
        val cevap = gonder(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent",
            "x-goog-api-key", geminiKey, govde
        )
        return cevap.getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
    }

    private fun groq(soru: String): String {
        fun mesaj(rol: String, t: String) = JSONObject().put("role", rol).put("content", t)
        val govde = JSONObject()
            .put("model", "openai/gpt-oss-120b")
            .put("messages", JSONArray().put(mesaj("system", kural)).put(mesaj("user", soru)))
        val cevap = gonder(
            "https://api.groq.com/openai/v1/chat/completions",
            "Authorization", "Bearer $groqKey", govde
        )
        return cevap.getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content")
    }

    private fun gonder(adres: String, baslik: String, deger: String, govde: JSONObject): JSONObject {
        val c = URL(adres).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 10000
            c.readTimeout = 30000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty(baslik, deger)
            c.outputStream.use { it.write(govde.toString().toByteArray()) }
            if (c.responseCode !in 200..299) throw RuntimeException("Hata kodu ${c.responseCode}")
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }
}
