package com.tulpar.asistan

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors

data class Saglayici(val ad: String, val anahtar: String, val adres: String, val model: String)

/** Sırayla yapay zekâları dener; kotası biten ya da hata veren atlanır. */
class Beyin(private val ayar: SharedPreferences) {

    companion object {
        const val BILGI_YOK = "Bu konuda bilgim yok."
        /** Kotası biten ya da anahtarı reddedilen sağlayıcı bir süre kenarda bekler. */
        private val bekleyenler = java.util.concurrent.ConcurrentHashMap<String, Long>()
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
        "Uydurma. Konu hakkında güvenilir bilgin yoksa yalnızca BILMIYORUM yaz."

    /**
     * Önce en geniş kotalı ikisi yarışır, ilk geçerli cevap kazanır; olmazsa diğerleri yarışır.
     * Bilmeyen susar. Hiçbirine ulaşılamazsa null döner.
     */
    fun sor(soru: String): String? {
        var bilmeyenVar = false
        val havuz = Executors.newCachedThreadPool()
        try {
            for (dalga in listOf(SAGLAYICILAR.take(2), SAGLAYICILAR.drop(2))) {
                val yaris = ExecutorCompletionService<String>(havuz)
                var sayi = 0
                for (s in dalga) {
                    val key = ayar.getString(s.anahtar, "") ?: ""
                    if (key.isBlank() || (bekleyenler[s.ad] ?: 0L) > System.currentTimeMillis()) continue
                    yaris.submit(Callable { istek(s, key, soru) })
                    sayi++
                }
                repeat(sayi) {
                    try {
                        val cevap = yaris.take().get()
                        if (!bilmiyor(cevap)) return cevap
                        bilmeyenVar = true
                    } catch (e: Exception) {
                        // Bu yarışmacı düştü; diğerini bekle.
                    }
                }
            }
        } finally {
            havuz.shutdown()
        }
        return if (bilmeyenVar) BILGI_YOK else null
    }

    private fun bilmiyor(cevap: String): Boolean {
        val c = cevap.replace('İ', 'i').replace('I', 'i').lowercase().filter { it.isLetter() }
        return c.length < 30 && c.contains("bilmiyorum")
    }

    fun anahtarVar() = SAGLAYICILAR.any { !ayar.getString(it.anahtar, "").isNullOrBlank() }

    private fun istek(s: Saglayici, key: String, soru: String): String {
        fun mesaj(rol: String, t: String) = JSONObject().put("role", rol).put("content", t)
        val govde = JSONObject()
            .put("model", s.model)
            .put("messages", JSONArray().put(mesaj("system", kural)).put(mesaj("user", soru)))
        // Kısa düşünme: sesli cevapta hız önemli.
        if (s.ad == "Gemini" || s.ad == "Groq") govde.put("reasoning_effort", "low")
        val c = URL(s.adres).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 5000
            c.readTimeout = 12000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Authorization", "Bearer $key")
            c.outputStream.use { it.write(govde.toString().toByteArray()) }
            if (c.responseCode in listOf(401, 402, 403, 429)) {
                bekleyenler[s.ad] = System.currentTimeMillis() + 10 * 60 * 1000
            }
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
