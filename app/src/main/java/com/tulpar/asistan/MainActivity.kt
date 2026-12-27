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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

/** Ana ekran; API anahtarları ve ses seçimi "Ayarlar" altında gizlidir. */
class MainActivity : Activity() {

    private val arka = Color.parseColor("#05030F")
    private val kart = Color.parseColor("#66221548")
    private val altin = Color.parseColor("#C4B5FD")
    private val yazi = Color.parseColor("#EDE9FE")
    private val soluk = Color.parseColor("#9C93C4")

    private lateinit var halka: Kure
    private lateinit var durumYazisi: TextView
    private lateinit var canli: TextView
    private var tts: TextToSpeech? = null

    private val zaman = Handler(Looper.getMainLooper())
    private val yenile = object : Runnable {
        override fun run() {
            val acik = TulparServisi.durum != "Kapalı"
            durumYazisi.text = TulparServisi.durum
            halka.acik = acik
            canli.text = if (TulparServisi.duyulan.isBlank()) "" else "Duyduğum: ${TulparServisi.duyulan}"
            zaman.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ayar = getSharedPreferences("tulpar", MODE_PRIVATE)
        window.statusBarColor = arka
        window.navigationBarColor = arka

        halka = Kure(this).apply {
            contentDescription = "Yaver küresi"
            setOnClickListener {
                if (TulparServisi.durum == "Kapalı") baslat()
                else startService(Intent(this@MainActivity, TulparServisi::class.java).setAction("DINLE"))
            }
        }
        durumYazisi = metin(18f, yazi)
        canli = metin(15f, altin)
        val ipucu = metin(14f, soluk).apply {
            text = "Küreye dokun: aç ya da hemen dinlet. Sesle: \"Yaver\""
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
        ayarlar.addView(dugme("Telefon izinlerini ver") {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.SEND_SMS,
                Manifest.permission.CALL_PHONE, Manifest.permission.READ_CALENDAR,
                Manifest.permission.WRITE_CALENDAR), 3)
        })
        ayarlar.addView(dugme("Sesimi tanıt (ses kilidi)") {
            if (TulparServisi.durum == "Kapalı") {
                Toast.makeText(this, "Önce küreye dokunup Yaver'i aç.", Toast.LENGTH_LONG).show()
            } else {
                startService(Intent(this, TulparServisi::class.java).setAction("TANIT"))
            }
        })
        ayarlar.addView(dugme("Ses kilidini kaldır") {
            ayar.edit().remove("sesizi_yaver").apply()
            Toast.makeText(this, "Ses kilidi kaldırıldı.", Toast.LENGTH_SHORT).show()
        })
        val duzeyler = listOf(0.75f to "Gevşek", 0.6f to "Normal", 0.45f to "Sıkı")
        fun duzeyAdi() = "Ses kilidi: " + (duzeyler.firstOrNull { it.first == ayar.getFloat("sinir", 0.6f) }?.second ?: "Normal")
        lateinit var hassasiyet: Button
        hassasiyet = dugme(duzeyAdi()) {
            val i = duzeyler.indexOfFirst { it.first == ayar.getFloat("sinir", 0.6f) }
            ayar.edit().putFloat("sinir", duzeyler[(i + 1) % duzeyler.size].first).apply()
            hassasiyet.text = duzeyAdi()
        }
        ayarlar.addView(hassasiyet)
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

        ayarlar.addView(dugme("Telefon içi yapay zekâ: dosyayı indir") {
            startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://huggingface.co/litert-community/Qwen3-0.6B/tree/main")))
        })
        ayarlar.addView(dugme("İndirilen .litertlm dosyasını seç") {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2)
        })

        val ayarDugmesi = dugme("⚙  Ayarlar") {
            ayarlar.visibility = if (ayarlar.visibility == View.GONE) View.VISIBLE else View.GONE
        }

        val kutu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(56), dp(24), dp(32))
        }
        kutu.addView(halka, LinearLayout.LayoutParams(dp(280), dp(280)))
        listOf(durumYazisi, canli, ipucu, durdur, ayarDugmesi, ayarlar).forEach {
            val yer = LinearLayout.LayoutParams(-1, -2)
            yer.topMargin = dp(16)
            kutu.addView(it, yer)
        }
        val kaydir = ScrollView(this).apply {
            isFillViewport = true
            addView(kutu)
        }
        setContentView(FrameLayout(this).apply {
            addView(Gokyuzu(this@MainActivity))
            addView(kaydir)
        })

        tts = TextToSpeech(this) { }
    }

    private fun dp(d: Int) = (d * resources.displayMetrics.density).toInt()

    private fun metin(boyut: Float, renk: Int) = TextView(this).apply {
        textSize = boyut
        setTextColor(renk)
        gravity = Gravity.CENTER
    }

    private fun dugme(ad: String, tikla: () -> Unit) = Button(this).apply {
        text = ad
        isAllCaps = false
        textSize = 16f
        setTextColor(yazi)
        background = GradientDrawable().apply {
            setColor(kart)
            cornerRadius = dp(28).toFloat()
            setStroke(dp(1), Color.parseColor("#667C5CFF"))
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
        t.speak("Merhaba, ben Yaver. Sesim böyle.", TextToSpeech.QUEUE_FLUSH, null, "deneme")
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

    override fun onActivityResult(kod: Int, sonuc: Int, veri: Intent?) {
        val adres = veri?.data ?: return
        if (kod != 2 || sonuc != RESULT_OK) return
        Toast.makeText(this, "Model kopyalanıyor, bekle...", Toast.LENGTH_LONG).show()
        val uygulama = applicationContext
        thread {
            val gecici = File(uygulama.filesDir, "yerel.tmp")
            val oldu = try {
                uygulama.contentResolver.openInputStream(adres)!!.use { g ->
                    gecici.outputStream().use { g.copyTo(it) }
                }
                Yerel.sifirla()
                gecici.renameTo(Yerel.dosya(uygulama))
            } catch (e: Exception) {
                gecici.delete()
                false
            }
            runOnUiThread {
                Toast.makeText(uygulama, if (oldu) "Telefon içi model hazır." else "Dosya alınamadı.",
                    Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onRequestPermissionsResult(kod: Int, izinler: Array<out String>, sonuclar: IntArray) {
        if (kod != 1) return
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
