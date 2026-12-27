package com.tulpar.asistan

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

/** Ana ekran; API anahtarları ve ses seçimi "Ayarlar" altında gizlidir. */
class MainActivity : Activity() {

    private val arka = Color.parseColor("#0B1120")
    private val kart = Color.parseColor("#172033")
    private val altin = Color.parseColor("#F5B942")
    private val yazi = Color.parseColor("#E8EDF5")
    private val soluk = Color.parseColor("#8A96AD")

    private lateinit var halka: TextView
    private lateinit var durumYazisi: TextView
    private lateinit var canli: TextView
    private var tts: TextToSpeech? = null

    private val zaman = Handler(Looper.getMainLooper())
    private val yenile = object : Runnable {
        override fun run() {
            val acik = TulparServisi.durum != "Kapalı"
            durumYazisi.text = TulparServisi.durum
            halka.background = daire(if (acik) altin else kart)
            halka.setTextColor(if (acik) arka else altin)
            canli.text = if (TulparServisi.duyulan.isBlank()) "" else "Duyduğum: ${TulparServisi.duyulan}"
            zaman.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ayar = getSharedPreferences("tulpar", MODE_PRIVATE)
        window.statusBarColor = arka
        window.navigationBarColor = arka

        halka = TextView(this).apply {
            text = "TULPAR"
            textSize = 30f
            gravity = Gravity.CENTER
            setOnClickListener {
                if (TulparServisi.durum == "Kapalı") baslat()
                else startService(Intent(this@MainActivity, TulparServisi::class.java).setAction("DINLE"))
            }
        }
        durumYazisi = metin(18f, yazi)
        canli = metin(15f, altin)
        val ipucu = metin(14f, soluk).apply {
            text = "Daireye dokun: aç ya da hemen dinlet. Sesle: \"Tulpar\""
        }
        val durdur = dugme("Dinlemeyi durdur") {
            stopService(Intent(this, TulparServisi::class.java))
        }

        val ayarlar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val alanlar = Beyin.SAGLAYICILAR.map { s ->
            s.anahtar to EditText(this).apply {
                hint = "${s.ad} API anahtarı"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                setText(ayar.getString(s.anahtar, ""))
                setTextColor(yazi)
                setHintTextColor(soluk)
            }
        }
        alanlar.forEach { ayarlar.addView(it.second) }
        ayarlar.addView(dugme("Anahtarları kaydet") {
            val d = ayar.edit()
            alanlar.forEach { (ad, kutu) -> d.putString(ad, kutu.text.toString().trim()) }
            d.apply()
            ayarlar.visibility = View.GONE
        })
        ayarlar.addView(dugme("Sesi değiştir ve dinle") { sesDegistir() })
        ayarlar.addView(Switch(this).apply {
            text = "Doğal erkek ses (Gemini, günlük kotalı)"
            setTextColor(yazi)
            isChecked = ayar.getBoolean("dogal", true)
            setOnCheckedChangeListener { _, acik -> ayar.edit().putBoolean("dogal", acik).apply() }
        })
        ayarlar.addView(Switch(this).apply {
            text = "Duyduklarımı göster (deneme için)"
            setTextColor(yazi)
            isChecked = ayar.getBoolean("goster", false)
            setOnCheckedChangeListener { _, acik ->
                ayar.edit().putBoolean("goster", acik).apply()
                if (!acik) TulparServisi.duyulan = ""
            }
        })

        val ayarDugmesi = dugme("⚙  Ayarlar") {
            ayarlar.visibility = if (ayarlar.visibility == View.GONE) View.VISIBLE else View.GONE
        }

        val kutu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(56), dp(24), dp(32))
        }
        kutu.addView(halka, LinearLayout.LayoutParams(dp(200), dp(200)))
        listOf(durumYazisi, canli, ipucu, durdur, ayarDugmesi, ayarlar).forEach {
            val yer = LinearLayout.LayoutParams(-1, -2)
            yer.topMargin = dp(16)
            kutu.addView(it, yer)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(arka)
            isFillViewport = true
            addView(kutu)
        })

        tts = TextToSpeech(this) { }
    }

    private fun dp(d: Int) = (d * resources.displayMetrics.density).toInt()

    private fun metin(boyut: Float, renk: Int) = TextView(this).apply {
        textSize = boyut
        setTextColor(renk)
        gravity = Gravity.CENTER
    }

    private fun daire(renk: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(renk)
        setStroke(dp(4), altin)
    }

    private fun dugme(ad: String, tikla: () -> Unit) = Button(this).apply {
        text = ad
        isAllCaps = false
        textSize = 16f
        setTextColor(yazi)
        background = GradientDrawable().apply {
            setColor(kart)
            cornerRadius = dp(16).toFloat()
        }
        setOnClickListener { tikla() }
    }

    /** Telefondaki Türkçe sesleri sırayla dener ve seçileni kaydeder. */
    private fun sesDegistir() {
        val t = tts ?: return
        val ayar = getSharedPreferences("tulpar", MODE_PRIVATE)
        t.language = Locale("tr", "TR")
        val sesler = t.voices.orEmpty()
            .filter { it.locale.language == "tr" && !it.isNetworkConnectionRequired }
            .sortedBy { it.name }
        if (sesler.isNotEmpty()) {
            val sira = (sesler.indexOfFirst { it.name == ayar.getString("ses", "") } + 1) % sesler.size
            t.voice = sesler[sira]
            ayar.edit().putString("ses", sesler[sira].name).apply()
        }
        t.setPitch(0.8f)
        t.speak("Merhaba, ben Tulpar. Sesim böyle.", TextToSpeech.QUEUE_FLUSH, null, "deneme")
    }

    private fun baslat() {
        val istenen = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) istenen.add(Manifest.permission.POST_NOTIFICATIONS)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(istenen.toTypedArray(), 1)
            return
        }
        // Arka plandan alarm kurabilmek için gerekli.
        if (!Settings.canDrawOverlays(this)) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        startForegroundService(Intent(this, TulparServisi::class.java))
    }

    override fun onRequestPermissionsResult(kod: Int, izinler: Array<out String>, sonuclar: IntArray) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) baslat()
        else durumYazisi.text = "Mikrofon izni olmadan seni duyamam."
    }

    override fun onResume() {
        super.onResume()
        zaman.post(yenile)
    }

    override fun onPause() {
        zaman.removeCallbacks(yenile)
        super.onPause()
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}
