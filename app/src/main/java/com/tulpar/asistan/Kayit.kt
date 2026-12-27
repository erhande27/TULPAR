package com.tulpar.asistan

import android.content.ContentValues
import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.provider.MediaStore
import java.io.File

/** Ses kaydı: Android 10 ve üstünde Music/Yaver klasörüne. */
class Kayit(private val context: Context) {
    private var kaydedici: MediaRecorder? = null

    val suruyor get() = kaydedici != null

    fun baslat(): Boolean = try {
        val ad = "yaver-${System.currentTimeMillis()}.m4a"
        @Suppress("DEPRECATION")
        val k = MediaRecorder()
        k.setAudioSource(MediaRecorder.AudioSource.MIC)
        k.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        k.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        if (Build.VERSION.SDK_INT >= 29) {
            val bilgi = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, ad)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Yaver")
            }
            val adres = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, bilgi)!!
            context.contentResolver.openFileDescriptor(adres, "w")!!.use {
                k.setOutputFile(it.fileDescriptor)
                k.prepare()
            }
        } else {
            k.setOutputFile(File(context.getExternalFilesDir(null), ad).path)
            k.prepare()
        }
        k.start()
        kaydedici = k
        true
    } catch (e: Exception) {
        false
    }

    fun bitir() {
        val k = kaydedici ?: return
        kaydedici = null
        try { k.stop() } catch (e: RuntimeException) { }
        k.release()
    }
}
