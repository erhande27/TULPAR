package com.tulpar.asistan

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import kotlin.math.sqrt

/**
 * Mikrofonu kendisi okur:
 *  - sesi yükseltir, böylece bağırmak gerekmez;
 *  - sessizlikte tanıma motorunu çalıştırmaz, böylece işlemci ve pil daha az harcanır.
 */
class Dinleyici(private val tanici: Recognizer, private val dinleyen: RecognitionListener) {
    private val ana = Handler(Looper.getMainLooper())
    @Volatile private var calisiyor = false
    private var is_: Thread? = null

    @Suppress("MissingPermission")
    fun basla(sureMs: Long = 0) {
        val enAz = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val kayit = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(enAz * 2, 32000))
        if (kayit.state != AudioRecord.STATE_INITIALIZED) {
            kayit.release()
            throw IllegalStateException("mikrofon meşgul")
        }
        kayit.startRecording()
        calisiyor = true
        is_ = Thread { dongu(kayit, sureMs) }.also { it.start() }
    }

    fun dur() {
        calisiyor = false
        is_?.join(1000)
        is_ = null
    }

    private fun bildir(is_: () -> Unit) {
        ana.post { if (calisiyor) is_() }
    }

    private fun dongu(kayit: AudioRecord, sureMs: Long) {
        val parca = ShortArray(1600) // 0,1 saniye
        val oncesi = ArrayDeque<ShortArray>()
        var taban = 200.0
        var kuyruk = 0
        val bas = SystemClock.elapsedRealtime()
        var sureDoldu = false
        try {
            while (calisiyor) {
                val n = kayit.read(parca, 0, parca.size)
                if (n < 0) throw IllegalStateException("mikrofon okunamadı ($n)")
                if (n == 0) continue
                var toplam = 0.0
                for (i in 0 until n) toplam += parca[i].toDouble() * parca[i]
                val guc = sqrt(toplam / n)
                // Ortam gürültüsü: sessizliğe hızlı, gürültüye yavaş uyum.
                taban = if (guc < taban) guc else taban * 1.01 + 0.5
                val sesVar = guc > maxOf(taban * 1.8, 90.0)
                val yuksek = ShortArray(n) { (parca[it] * 3).coerceIn(-32768, 32767).toShort() }

                if (sesVar) {
                    if (kuyruk == 0) {
                        // Kelimenin başı kaçmasın diye önceki yarım saniyeyi de ver.
                        while (oncesi.isNotEmpty()) isle(oncesi.removeFirst())
                    }
                    kuyruk = 12
                }
                if (kuyruk > 0) {
                    isle(yuksek)
                    if (--kuyruk == 0) {
                        val son = tanici.finalResult
                        bildir { dinleyen.onResult(son) }
                    }
                } else {
                    oncesi.addLast(yuksek)
                    if (oncesi.size > 5) oncesi.removeFirst()
                }
                if (sureMs > 0 && !sureDoldu && SystemClock.elapsedRealtime() - bas > sureMs) {
                    sureDoldu = true
                    bildir { dinleyen.onTimeout() }
                }
            }
        } catch (e: Exception) {
            bildir { dinleyen.onError(e) }
        } finally {
            try { kayit.stop() } catch (e: IllegalStateException) { }
            kayit.release()
        }
    }

    private fun isle(veri: ShortArray) {
        if (tanici.acceptWaveForm(veri, veri.size)) {
            val sonuc = tanici.result
            bildir { dinleyen.onResult(sonuc) }
        } else {
            val ara = tanici.partialResult
            bildir { dinleyen.onPartialResult(ara) }
        }
    }
}
