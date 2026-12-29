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
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.provider.AlarmClock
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
    private lateinit var cevapKutusu: LinearLayout
    private var gosterilen: Yanit? = null
    private lateinit var menu: FrameLayout

    private val zaman = Handler(Looper.getMainLooper())
    private val yenile = object : Runnable {
        override fun run() {
            val acik = TulparServisi.durum != "Kapalı"
            durumYazisi.text = TulparServisi.durum
            halka.acik = acik
            canli.text = if (TulparServisi.duyulan.isBlank()) "" else "Duyduğum: ${TulparServisi.duyulan}"
            cevabiGoster()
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
        cevapKutusu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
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
        val alanlar = Beyin.SAGLAYICILAR.distinctBy { it.anahtar }.map { s ->
            s.anahtar to EditText(this).apply {
                hint = "${s.ad} API anahtarı"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                setText(ayar.getString(s.anahtar, ""))
                setTextColor(yazi)
                setHintTextColor(soluk)
            }
        }
        val aramaKutusu = EditText(this).apply {
            hint = "Tavily arama anahtarı (isteğe bağlı)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(ayar.getString("tavily", ""))
            setTextColor(yazi)
            setHintTextColor(soluk)
        }
        alanlar.forEach { ayarlar.addView(it.second) }
        ayarlar.addView(aramaKutusu)
        ayarlar.addView(dugme("Anahtarları kaydet") {
            val d = ayar.edit()
            alanlar.forEach { (ad, kutu) -> d.putString(ad, kutu.text.toString().trim()) }
            d.putString("tavily", aramaKutusu.text.toString().trim())
            d.apply()
            ayarlar.visibility = View.GONE
        })
        val sonuc = metin(14f, yazi)
        ayarlar.addView(dugme("Bağlantıları test et") {
            sonuc.text = "Deneniyor, bir dakika sürebilir..."
            val beyin = Beyin(ayar)
            thread {
                val rapor = beyin.sina()
                runOnUiThread { sonuc.text = rapor }
            }
        })
        ayarlar.addView(sonuc)
        ayarlar.addView(dugme("Arka planda kapanmasın (pil ayarı)") {
            Toast.makeText(this, "Pil tasarrufunda \"Kısıtlama yok\" seç, Otomatik başlatmayı aç.",
                Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        ayarlar.addView(dugme("Telefon izinlerini ver") {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.READ_CONTACTS, Manifest.permission.SEND_SMS,
                Manifest.permission.CALL_PHONE, Manifest.permission.READ_CALENDAR,
                Manifest.permission.WRITE_CALENDAR,
                if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
                else Manifest.permission.READ_EXTERNAL_STORAGE), 3)
        })
        ayarlar.addView(dugme("Sesimi tanıt (ses kilidi)") {
            if (TulparServisi.durum == "Kapalı") {
                Toast.makeText(this, "Önce küreye dokunup Yaver'i aç.", Toast.LENGTH_LONG).show()
            } else {
                startService(Intent(this, TulparServisi::class.java).setAction("TANIT"))
            }
        })
        ayarlar.addView(dugme("Ses kilidini kaldır") {
            ayar.edit().remove("sesizi_yaver").remove("sinir").remove("sinir_oto").apply()
            Toast.makeText(this, "Ses kilidi kaldırıldı.", Toast.LENGTH_SHORT).show()
        })
        val duzeyler = listOf<Float?>(null, 0.8f, 0.5f)
        fun secili() = if (ayar.contains("sinir")) ayar.getFloat("sinir", 0.65f) else null
        fun duzeyAdi() = "Ses kilidi ayarı: " +
            when (secili()) { null -> "Otomatik"; 0.8f -> "Gevşek"; else -> "Sıkı" }
        lateinit var hassasiyet: Button
        hassasiyet = dugme(duzeyAdi()) {
            val yeni = duzeyler[(duzeyler.indexOf(secili()) + 1) % duzeyler.size]
            if (yeni == null) ayar.edit().remove("sinir").apply() else ayar.edit().putFloat("sinir", yeni).apply()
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

        ayarlar.addView(Switch(this).apply {
            text = "Masaya 3 kez tıklayınca dinle"
            setTextColor(yazi)
            isChecked = ayar.getBoolean("vurus", false)
            setOnCheckedChangeListener { _, acik ->
                ayar.edit().putBoolean("vurus", acik).apply()
                if (TulparServisi.durum != "Kapalı") {
                    startService(Intent(this@MainActivity, TulparServisi::class.java).setAction("VURUS"))
                }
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
        kutu.addView(halka, LinearLayout.LayoutParams(dp(280), dp(280)))
        listOf(durumYazisi, canli, cevapKutusu, ipucu).forEach {
            val yer = LinearLayout.LayoutParams(-1, -2)
            yer.topMargin = dp(16)
            kutu.addView(it, yer)
        }
        val kaydir = ScrollView(this).apply {
            isFillViewport = true
            addView(kutu)
        }
        // Sol menü: üç çizgiye dokununca açılır.
        val icerik = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(96), dp(16), dp(32))
        }
        val sohbet = dugme("💬  Yazışma") { startActivity(Intent(this, SohbetActivity::class.java)) }
        val ben = dugme("👤  Ben ve ailem") { profilAc() }
        val rotaYaz = dugme("🚛  Adres yaz, rota aç") { adresSor() }
        val almanca = dugme("🇩🇪  Almanca cümleler") { almancaAc() }
        val ders = dugme("📚  Günün Almanca dersi") { dersAc() }
        val igne = dugme("💉  İğne hatırlatıcı") { igneAc() }
        val molaDugmesi = dugme("⏱  Sürüş ve mola sayacı") { molaAc() }
        listOf(sohbet, rotaYaz, molaDugmesi, igne, ders, almanca, ben, durdur, ayarDugmesi, ayarlar).forEach {
            icerik.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }
        menu = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#AA000000"))
            setOnClickListener { visibility = View.GONE }
            addView(ScrollView(context).apply {
                isFillViewport = true
                isClickable = true
                setBackgroundColor(Color.parseColor("#0F0A24"))
                addView(icerik)
            }, FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.86).toInt(), -1))
        }
        val cizgiler = dugme("☰") { menu.visibility = View.VISIBLE }.apply {
            contentDescription = "Menü"
            textSize = 22f
        }
        setContentView(FrameLayout(this).apply {
            addView(Gokyuzu(this@MainActivity))
            addView(kaydir)
            addView(cizgiler, FrameLayout.LayoutParams(dp(56), dp(48)).apply {
                leftMargin = dp(12)
                topMargin = dp(36)
            })
            addView(menu)
        })

        tts = TextToSpeech(this) { }
        intent?.let { ekstraAc(it) }
    }

    override fun onNewIntent(niyet: Intent) {
        super.onNewIntent(niyet)
        ekstraAc(niyet)
    }

    private fun ekstraAc(n: Intent) {
        if (n.getBooleanExtra("almanca", false)) almancaAc()
        if (n.getBooleanExtra("ders", false)) dersAc()
        if (n.getBooleanExtra("igne", false)) igneAc()
    }

    private fun dersAc() {
        val ayar = getSharedPreferences("tulpar", MODE_PRIVATE)
        val bugun = java.text.SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(java.util.Date())
        var sira = ayar.getInt("dersSira", 0)
        if (ayar.getString("dersGun", "") != bugun) {
            if (ayar.contains("dersGun")) sira = (sira + 5) % Almanya.DERSLER.size
            ayar.edit().putInt("dersSira", sira).putString("dersGun", bugun).apply()
        }
        cumleler("Bugünün 5 cümlesi: dokun, tekrar et", Almanya.DERSLER.drop(sira).take(5))
    }

    private fun igneAc() {
        val adlar = arrayOf("Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar")
        val gunler = intArrayOf(2, 3, 4, 5, 6, 7, 1) // java.util.Calendar gün numaraları
        val secili = BooleanArray(7)
        AlertDialog.Builder(this)
            .setTitle("İğne günün hangisi?")
            .setMultiChoiceItems(adlar, secili) { _, i, v -> secili[i] = v }
            .setPositiveButton("Saati seç") { _, _ ->
                val liste = ArrayList(gunler.indices.filter { secili[it] }.map { gunler[it] })
                if (liste.isEmpty()) {
                    Toast.makeText(this, "En az bir gün seç.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                TimePickerDialog(this, { _, saat, dakika ->
                    // Telefonun saat uygulamasına haftalık alarm: Yaver kapalıyken de çalar.
                    val alarm = Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, saat)
                        .putExtra(AlarmClock.EXTRA_MINUTES, dakika)
                        .putExtra(AlarmClock.EXTRA_DAYS, liste)
                        .putExtra(AlarmClock.EXTRA_MESSAGE, "Enbrel iğnesi")
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    val oldu = try {
                        startActivity(alarm)
                        true
                    } catch (e: Exception) {
                        false
                    }
                    Toast.makeText(this, if (oldu) "Alarmı gönderdim. Saat uygulamasından kontrol et."
                        else "Alarm kuramadım.", Toast.LENGTH_LONG).show()
                }, 20, 0, true).show()
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun almancaAc() {
        cumleler("Dokun, Almanca okusun", Almanya.KALIPLAR)
    }

    private fun cumleler(baslik: String, liste: List<Pair<String, String>>) {
        val adlar = liste.map { "${it.first}\n${it.second}" }.toTypedArray()
        val pencere = AlertDialog.Builder(this)
            .setTitle(baslik)
            .setItems(adlar, null)
            .setNegativeButton("Kapat", null)
            .create()
        pencere.show()
        // Pencere açık kalsın; art arda birkaç cümle okutulabilsin.
        pencere.listView.setOnItemClickListener { _, _, sira, _ ->
            tts?.language = Locale.GERMANY
            tts?.speak(liste[sira].second, TextToSpeech.QUEUE_FLUSH, null, "almanca")
        }
    }

    private fun molaAc() {
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4)
        val isler = arrayOf("Sürüşe başladım", "Mola veriyorum", "Durum ne?", "Günü bitirdim")
        AlertDialog.Builder(this)
            .setTitle("Mola sayacı")
            .setItems(isler) { _, i ->
                val cevap = when (i) {
                    0 -> Mola.basla(this)
                    1 -> Mola.mola(this)
                    2 -> Mola.durum(this)
                    else -> Mola.bitir(this)
                }
                AlertDialog.Builder(this).setMessage(cevap).setPositiveButton("Tamam", null).show()
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun adresSor() {
        val kutu = EditText(this).apply { hint = "Örnek: Musterstraße 5, 20095 Hamburg" }
        AlertDialog.Builder(this)
            .setTitle("Nereye?")
            .setView(kutu)
            .setPositiveButton("Rota aç") { _, _ ->
                val adres = kutu.text.toString().trim()
                if (adres.isNotEmpty()) {
                    AlertDialog.Builder(this).setMessage(Almanya.rotaAc(this, adres))
                        .setPositiveButton("Tamam", null).show()
                }
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun profilAc() {
        val ayar = getSharedPreferences("tulpar", MODE_PRIVATE)
        val alanlar = listOf(
            "sehir" to "Almanya'da şehir",
            "depo" to "İş yeri / depo adresi",
            "hastalik" to "Kronik hastalığım",
            "aile" to "Ailem (örnek: eşim, 2 çocuk)",
            "acilNo" to "Acilde mesaj gidecek numara (+49... / +90...)"
        ).map { (ad, ipucu) ->
            ad to EditText(this).apply {
                hint = ipucu
                setText(ayar.getString(ad, ""))
            }
        }
        val tirci = Switch(this).apply {
            text = "Tır şoförüyüm (araba rotası açma)"
            isChecked = ayar.getBoolean("tirci", false)
        }
        val not = TextView(this).apply {
            text = "Şehir, hastalık ve aile bilgisi, sana uygun cevap için sorularınla birlikte " +
                "yapay zekâ servislerine gönderilir. İstemezsen boş bırak."
        }
        val liste = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
            alanlar.forEach { addView(it.second) }
            addView(tirci)
            addView(not)
        }
        AlertDialog.Builder(this)
            .setTitle("Ben ve ailem")
            .setView(ScrollView(this).apply { addView(liste) })
            .setPositiveButton("Kaydet") { _, _ ->
                val d = ayar.edit()
                alanlar.forEach { (ad, kutu) -> d.putString(ad, kutu.text.toString().trim()) }
                d.putBoolean("tirci", tirci.isChecked).apply()
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    /** Son cevabı, altında küçük yazıyla dayanağı ve dokunulabilir kaynaklarıyla gösterir. */
    private fun cevabiGoster() {
        val y = TulparServisi.sonCevap
        if (y === gosterilen) return
        gosterilen = y
        cevapKutusu.removeAllViews()
        if (y == null) return
        cevapKutusu.addView(metin(15f, yazi).apply {
            text = y.metin
            setTextIsSelectable(true)
        })
        if (y.dayanak.isNotBlank()) cevapKutusu.addView(metin(12f, soluk).apply {
            text = y.dayanak
            setPadding(0, dp(8), 0, 0)
        })
        y.kaynaklar.forEach { k ->
            cevapKutusu.addView(metin(12f, altin).apply {
                text = "🔗 ${k.baslik.take(70)}"
                setPadding(0, dp(8), 0, 0)
                setOnClickListener {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(k.adres)))
                    } catch (e: Exception) {
                        Toast.makeText(this@MainActivity, "Bağlantı açılamadı.", Toast.LENGTH_SHORT).show()
                    }
                }
            })
        }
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

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (menu.visibility == View.VISIBLE) menu.visibility = View.GONE
        else @Suppress("DEPRECATION") super.onBackPressed()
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
