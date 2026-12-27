package com.tulpar.asistan

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** Yalnızca ayar ekranı: anahtarları kaydeder, dinlemeyi başlatır. */
class MainActivity : Activity() {

    private lateinit var ekran: TextView
    private lateinit var canli: TextView
    private val zaman = Handler(Looper.getMainLooper())
    private val yenile = object : Runnable {
        override fun run() {
            canli.text = "\nDurum: ${TulparServisi.durum}\nDuyduğum: ${TulparServisi.duyulan}"
            zaman.postDelayed(this, 500)
        }
    }

    override fun onResume() {
        super.onResume()
        zaman.post(yenile)
    }

    override fun onPause() {
        zaman.removeCallbacks(yenile)
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ayar = getSharedPreferences("tulpar", MODE_PRIVATE)

        fun alan(ipucu: String, ad: String) = EditText(this).apply {
            hint = ipucu
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(ayar.getString(ad, ""))
        }
        val alanlar = Beyin.SAGLAYICILAR.map { it.anahtar to alan("${it.ad} API anahtarı", it.anahtar) }
        val baslat = Button(this).apply {
            text = "Kaydet ve dinlemeyi başlat"
            setOnClickListener {
                val d = ayar.edit()
                alanlar.forEach { (ad, kutu) -> d.putString(ad, kutu.text.toString().trim()) }
                d.apply()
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
        val dene = Button(this).apply {
            text = "Deneme: adını söylemeden dinle"
            setOnClickListener {
                if (TulparServisi.durum == "Kapalı") {
                    ekran.text = "Önce dinlemeyi başlat."
                } else {
                    startService(Intent(this@MainActivity, TulparServisi::class.java).setAction("DINLE"))
                }
            }
        }
        canli = TextView(this).apply { textSize = 18f }
        val goster = Switch(this).apply {
            text = "Duyduklarımı göster (deneme için)"
            isChecked = ayar.getBoolean("goster", false)
            setOnCheckedChangeListener { _, acik ->
                ayar.edit().putBoolean("goster", acik).apply()
                if (!acik) TulparServisi.duyulan = ""
            }
        }

        val kutu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 80, 40, 40)
            (alanlar.map { it.second } + listOf(baslat, dene, durdur, goster, ekran, canli)).forEach { addView(it) }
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
