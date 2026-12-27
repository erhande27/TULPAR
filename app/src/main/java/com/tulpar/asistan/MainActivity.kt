package com.tulpar.asistan

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Yalnızca ayar ekranı: anahtarları kaydeder, dinlemeyi başlatır. */
class MainActivity : Activity() {

    private lateinit var ekran: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ayar = getSharedPreferences("tulpar", MODE_PRIVATE)

        fun alan(ipucu: String, ad: String) = EditText(this).apply {
            hint = ipucu
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(ayar.getString(ad, ""))
        }
        val gemini = alan("Gemini API anahtarı", "gemini")
        val groq = alan("Groq API anahtarı (yedek)", "groq")
        val baslat = Button(this).apply {
            text = "Kaydet ve dinlemeyi başlat"
            setOnClickListener {
                ayar.edit()
                    .putString("gemini", gemini.text.toString().trim())
                    .putString("groq", groq.text.toString().trim())
                    .apply()
                baslat()
            }
        }
        val durdur = Button(this).apply {
            text = "Dinlemeyi durdur"
            setOnClickListener {
                stopService(Intent(this@MainActivity, TulparServisi::class.java))
                ekran.text = "Durduruldu."
            }
        }
        ekran = TextView(this).apply { textSize = 18f }

        val kutu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 80, 40, 40)
            listOf(gemini, groq, baslat, durdur, ekran).forEach { addView(it) }
        }
        setContentView(ScrollView(this).apply { addView(kutu) })
    }

    private fun baslat() {
        val istenen = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) istenen.add(Manifest.permission.POST_NOTIFICATIONS)
        val eksik = istenen.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(eksik.toTypedArray(), 1)
            return
        }
        // Arka plandan alarm kurabilmek için gerekli.
        if (!Settings.canDrawOverlays(this)) {
            ekran.text = "\"Diğer uygulamaların üzerinde göster\" iznini aç, geri dön ve tekrar başlat."
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        startForegroundService(Intent(this, TulparServisi::class.java))
        ekran.text = "Tulpar açık. Uygulamadan çıkabilirsin; \"Tulpar\" de, \"Efendim?\" sesini bekle."
    }

    override fun onRequestPermissionsResult(kod: Int, izinler: Array<out String>, sonuclar: IntArray) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) baslat()
        else ekran.text = "Mikrofon izni olmadan seni duyamam."
    }
}
