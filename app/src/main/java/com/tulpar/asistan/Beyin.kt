package com.tulpar.asistan

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Saglayici(val ad: String, val anahtar: String, val adres: String, val model: String)

/** Sırayla yapay zekâları dener; kotası biten ya da hata veren atlanır. */
class Beyin(private val ayar: SharedPreferences) {

    companion object {
        val SAGLAYICILAR = listOf(
            Saglayici("Gemini", "gemini",
                "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", "gemini-flash-latest"),
            Saglayici("Groq", "groq",
                "https://api.groq.com/openai/v1/chat/completions", "openai/gpt-oss-120b"),
            Saglayici("OpenRouter", "openrouter",
                "https://openrouter.ai/api/v1/chat/completions", "openrouter/free"),
            Saglayici("NVIDIA", "nvidia",
                "https://integrate.api.nvidia.com/v1/chat/completions", "nvidia/nemotron-3.5-bolt-e4b"),
            Saglayici("SambaNova", "sambanova",
                "https://api.sambanova.ai/v1/chat/completions", "gpt-oss-120b")
        )
    }

    private val kural = "Adın Tulpar. Türkçe, kısa ve net cevap ver; cevabın sesli okunacak. " +
        "Emin olmadığın ya da bilmediğin konuda uydurma, 'bilmiyorum' de."

    /** Hiçbirine ulaşılamazsa null döner. */
    fun sor(soru: String): String? {
        for (s in SAGLAYICILAR) {
            val key = ayar.getString(s.anahtar, "") ?: ""
            if (key.isBlank()) continue
            try {
                return istek(s, key, soru)
            } catch (e: Exception) {
                // Sıradakine geç.
            }
        }
        return null
    }

    fun anahtarVar() = SAGLAYICILAR.any { !ayar.getString(it.anahtar, "").isNullOrBlank() }

    private fun istek(s: Saglayici, key: String, soru: String): String {
        fun mesaj(rol: String, t: String) = JSONObject().put("role", rol).put("content", t)
        val govde = JSONObject()
            .put("model", s.model)
            .put("messages", JSONArray().put(mesaj("system", kural)).put(mesaj("user", soru)))
        val c = URL(s.adres).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 8000
            c.readTimeout = 25000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Authorization", "Bearer $key")
            c.outputStream.use { it.write(govde.toString().toByteArray()) }
            if (c.responseCode !in 200..299) throw RuntimeException("Hata kodu ${c.responseCode}")
            val cevap = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                .getJSONArray("choices").getJSONObject(0).getJSONObject("message")
            if (cevap.isNull("content")) throw RuntimeException("Boş cevap")
            return cevap.getString("content").ifBlank { throw RuntimeException("Boş cevap") }
        } finally {
            c.disconnect()
        }
    }
}
