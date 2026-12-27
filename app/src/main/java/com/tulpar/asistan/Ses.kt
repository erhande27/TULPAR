package com.tulpar.asistan

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Gemini'nin doğal erkek sesi. Kota biterse ya da hata olursa telefonun sesi kullanılır. */
class Ses(context: Context) {

    private val klasor = File(context.filesDir, "ses").apply { mkdirs() }
    private val anahtar = context.getSharedPreferences("tulpar", Context.MODE_PRIVATE)
    private val modeller = listOf("gemini-3.8-flash-lite-tts", "gemini-3.8-flash-tts")
    private val bekleyenler = java.util.concurrent.ConcurrentHashMap<String, Long>()

    @Volatile private var sira = 0
    @Volatile private var calan: AudioTrack? = null

    fun dur() {
        sira++
        try { calan?.pause() } catch (e: IllegalStateException) { }
    }

    /** Arka planda çağrılır. Söyleyebildiyse (ya da iptal edildiyse) true döner. */
    fun soyle(metin: String): Boolean {
        val benim = ++sira
        // Yalnızca kısa kalıplar saklanır; kota harcamadan anında çalınır.
        val dosya = if (metin.length <= 60) File(klasor, "${metin.hashCode()}.pcm") else null
        return try {
            val veri = if (dosya?.exists() == true) dosya.readBytes()
            else uret(metin)?.also { dosya?.writeBytes(it) } ?: return false
            if (benim == sira) cal(veri, benim)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun uret(metin: String): ByteArray? {
        val key = anahtar.getString("gemini", "") ?: ""
        if (key.isBlank()) return null
        val ses = JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", "Charon"))
        val govde = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", metin)))))
            .put("generationConfig", JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", ses)))
        for (model in modeller) {
            if ((bekleyenler[model] ?: 0L) > System.currentTimeMillis()) continue
            val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                .openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"
                c.connectTimeout = 5000
                c.readTimeout = 12000
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("x-goog-api-key", key)
                c.outputStream.use { it.write(govde.toString().toByteArray()) }
                if (c.responseCode !in 200..299) {
                    bekleyenler[model] = System.currentTimeMillis() + 10 * 60 * 1000
                    continue
                }
                val b64 = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                    .getJSONArray("candidates").getJSONObject(0).getJSONObject("content")
                    .getJSONArray("parts").getJSONObject(0).getJSONObject("inlineData").getString("data")
                return hamSes(Base64.decode(b64, Base64.DEFAULT))
            } catch (e: Exception) {
                // Diğer modeli dene.
            } finally {
                c.disconnect()
            }
        }
        return null
    }

    /** Yanıt WAV ise başlığı atar; değilse zaten ham 24 kHz PCM'dir. */
    private fun hamSes(b: ByteArray): ByteArray {
        if (b.size < 44 || String(b, 0, 4) != "RIFF") return b
        for (i in 12 until b.size - 8) {
            if (String(b, i, 4) == "data") return b.copyOfRange(i + 8, b.size)
        }
        return b.copyOfRange(44, b.size)
    }

    private fun cal(veri: ByteArray, benim: Int) {
        val iz = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(24000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(veri.size)
            .build()
        try {
            iz.write(veri, 0, veri.size)
            calan = iz
            iz.play()
            val bitis = System.currentTimeMillis() + veri.size / 48 + 1000
            while (benim == sira && iz.playbackHeadPosition < veri.size / 2 &&
                System.currentTimeMillis() < bitis) Thread.sleep(50)
        } finally {
            calan = null
            iz.release()
        }
    }
}
