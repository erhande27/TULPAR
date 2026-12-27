package com.tulpar.asistan

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File

/** Telefonun içinde çalışan küçük yapay zekâ: kota bitse de internet gitse de cevap verir. */
object Yerel {
    private var motor: Engine? = null

    fun dosya(context: Context) = File(context.filesDir, "yerel.litertlm")

    /** Yeni model seçilince eskisini bellekten atar. */
    @Synchronized
    fun sifirla() {
        motor?.close()
        motor = null
    }

    @Synchronized
    fun sor(context: Context, soru: String): String? {
        val model = dosya(context)
        if (!model.exists()) return null
        return try {
            val m = motor ?: Engine(
                EngineConfig(modelPath = model.path, backend = Backend.CPU(), cacheDir = context.cacheDir.path)
            ).also {
                it.initialize()
                motor = it
            }
            val cevap = m.createConversation().use {
                it.sendMessage("Türkçe, en fazla iki cümleyle cevap ver. Bilmiyorsan 'Bilmiyorum' de. " +
                    "Soru: $soru /no_think").toString()
            }
            cevap.replace(Regex("(?s)<think>.*?</think>"), "").trim().ifBlank { null }
        } catch (e: Throwable) {
            null
        }
    }
}
