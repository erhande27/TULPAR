package com.tulpar.asistan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.AlarmClock
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.SpeakerModel
import org.vosk.android.StorageService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import android.speech.RecognitionListener as KomutDinleyici
import org.vosk.android.RecognitionListener as UyandirmaDinleyici

/** Arka planda "Tulpar" kelimesini bekler, duyunca komutu alır. */
class TulparServisi : Service(), UyandirmaDinleyici {

    /** Ayar ekranında gösterilen durum; sorun aramayı kolaylaştırır. */
    companion object {
        var durum = "Kapalı"
        var duyulan = ""
        var onayMetni = ""
        private const val ONAY_SOZLUK = "[\"onaylıyorum\", \"iptal\", \"hayır\", \"[unk]\"]"
        private const val SUS_SOZLUK =
            "[\"yaver sus\", \"yaver dur\", \"yaver\", \"sus\", \"dur\", \"yavaş\", \"yarın\", \"yer\", \"var\", \"[unk]\"]"
        private const val ANLAMADIM = "Seni anlayamadım, tekrar çağırır mısın?"
        /** Ana ekranda gösterilen son cevap; yalnızca bellekte durur. */
        @Volatile var sonCevap: Yanit? = null
    }

    private val ana = Handler(Looper.getMainLooper())
    private lateinit var tts: TextToSpeech
    private lateinit var ses: Ses
    private var model: Model? = null
    private var tanici: Recognizer? = null
    private var uyandirma: Dinleyici? = null
    private var komut: SpeechRecognizer? = null
    private var kilit: PowerManager.WakeLock? = null
    private var kapandi = false
    private var yukleniyor = false
    private var komutModu = false
    private var sesModeli: SpeakerModel? = null
    private var tanitim: MutableList<DoubleArray>? = null
    private var konustu = false
    private var sonDuyulan = ""
    private var susturuldu = false
    private val sesiAc = Runnable { sustur(false) }

    /** Konuşma tanımanın "bip" sesini duyulmaz yapar. */
    private fun sustur(evet: Boolean) {
        ana.removeCallbacks(sesiAc)
        if (susturuldu == evet) return
        susturuldu = evet
        val am = getSystemService(AudioManager::class.java)
        val yon = if (evet) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        for (akis in intArrayOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM)) {
            try { am.adjustStreamVolume(akis, yon, 0) } catch (e: SecurityException) { }
        }
    }
    private val komutlar by lazy { Komutlar(this) }
    private val vurus by lazy { Vurus(this) { vurusGeldi() } }

    /** Masaya üç tık: ses çıkarmadan, yalnızca titreşimle komut dinlemeye geçer. */
    private fun vurusGeldi() {
        val bostayim = uyandirma != null && !konusuyor && !onayModu && !komutModu && tanitim == null
        if (kapandi || !bostayim) return
        sus()
        soruAcik = false
        bekleyenCevap = null
        dil = null
        komutDinle()
    }

    /** Başka bir uygulama mikrofonu kullanacaksa bir süre çekilir. */
    fun mikrofonuBirak(ms: Long) {
        uyandirmayiKapat()
        ana.removeCallbacks(yenidenBekle)
        ana.postDelayed(yenidenBekle, ms)
        guncelle("Şarkı aranıyor...")
        titre()
    }
    private val kayitci by lazy { Kayit(this) }
    private var bekleyenCevap: ((String) -> Unit)? = null
    private var bekleyenIs: (() -> Unit)? = null
    private var onayModu = false
    private var konusuyor = false
    /** Yaver bir soru sordu, cevap bekliyor. */
    private var soruAcik = false
    private var tekrarHakki = 1
    private var oturum = 0
    private var konusmaNo = 0
    private var islemNo = 0
    private val dinlemeyeBasla = Runnable { taniyiciBaslat() }
    private val yenidenBekle = Runnable { bekle() }
    private var dil: Pair<String, String>? = null

    private val onaySuresi = Runnable { iptal("Onay gelmedi, iptal ettim.") }
    private val kayitSonu = Runnable { kaydiBitir() }

    fun de(metin: String) = soyle(metin, hizli = true)

    /** İnternet isteyen işi arka planda yapıp sonucunu okur ve ekranda gösterir. */
    fun arkada(is_: () -> Yanit) {
        guncelle("Hazırlıyorum...")
        val no = ++islemNo
        thread {
            val sonuc = is_()
            ana.post {
                if (kapandi || no != islemNo) return@post
                sonCevap = sonuc
                soyle(sonuc.metin, hizli = true)
            }
        }
    }

    /** Uzun okuma sırasında yalnızca "Yaver sus" / "Yaver dur" dinlenir. */
    private fun susmayiDinle() {
        val m = model ?: return
        if (uyandirma != null) return
        try {
            val r = Recognizer(m, 16000f, SUS_SOZLUK)
            tanici = r
            konusuyor = true
            uyandirma = Dinleyici(r, this).also { it.basla() }
        } catch (e: Exception) {
            uyandirmayiKapat()
        }
    }

    fun sorCevap(soru: String, devam: (String) -> Unit) {
        bekleyenCevap = devam
        soruAcik = true
        tekrarHakki = 1
        soyle(soru, "sor", hizli = true)
    }

    fun yabanciDinle(ad: String, kod: String) {
        if (!internetVar()) return de("Çeviri için internet gerekiyor.")
        dil = ad to kod
        soruAcik = true
        tekrarHakki = 1
        soyle("Konuşsun, dinliyorum.", "sor", hizli = true)
    }

    fun kayit(dakika: Int) {
        soyle("$dakika dakikalık kayıt başlıyor. Küreye dokunursan biter.", "kayit$dakika", hizli = true)
    }

    private fun kaydiBitir() {
        ana.removeCallbacks(kayitSonu)
        if (!kayitci.suruyor) return
        kayitci.bitir()
        de("Kaydı Yaver klasörüne aldım.")
    }

    /** Orta riskte tanınan sesle, yüksek riskte ya da ses izi yoksa ekrandan onay. */
    fun onayIste(metin: String, yuksek: Boolean, islem: () -> Unit) {
        bekleyenIs = islem
        onayMetni = metin
        ana.removeCallbacks(onaySuresi)
        if (yuksek || sesModeli == null || !SesKimligi.kayitli(ayarlar())) ekranOnayi()
        else soyle("$metin. Onaylıyor musun?", "onay", hizli = true)
    }

    private fun ekranOnayi() {
        ana.removeCallbacks(onaySuresi)
        ana.postDelayed(onaySuresi, 30000)
        try {
            startActivity(Intent(this, OnayActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } catch (e: Exception) {
            iptal("Onay ekranını açamadım.")
            return
        }
        soyle("$onayMetni. Onay için ekrana dokun.", hizli = true)
    }

    private fun onayDinle() {
        val m = model ?: return
        uyandirmayiKapat()
        try {
            val r = Recognizer(m, 16000f, ONAY_SOZLUK)
            sesModeli?.let { r.setSpeakerModel(it) }
            tanici = r
            onayModu = true
            uyandirma = Dinleyici(r, this).also { it.basla(10000) }
            guncelle("\"Onaylıyorum\" ya da \"iptal\" de")
        } catch (e: Exception) {
            ekranOnayi()
        }
    }

    private fun onayla() {
        ana.removeCallbacks(onaySuresi)
        val islem = bekleyenIs ?: return
        bekleyenIs = null
        onayModu = false
        uyandirmayiKapat()
        islem()
    }

    private fun iptal(neden: String) {
        ana.removeCallbacks(onaySuresi)
        if (bekleyenIs == null) return
        bekleyenIs = null
        onayModu = false
        uyandirmayiKapat()
        de(neden)
    }

    private fun sonrasi(kimlik: String) {
        when {
            kimlik == "sor" -> komutDinle()
            kimlik == "onay" -> onayDinle()
            kimlik.startsWith("kayit") -> {
                val dakika = kimlik.removePrefix("kayit").toInt()
                uyandirmayiKapat()
                if (kayitci.baslat()) {
                    ana.postDelayed(kayitSonu, dakika * 60000L)
                    guncelle("Kayıt sürüyor. Bitirmek için küreye dokun.")
                } else de("Kayıt başlatamadım.")
            }
            kimlik == "bekleme" -> {}
            else -> bekle()
        }
    }

    /** Çağrıldıktan sonra ses gelmezse yeniden uykuya döner. */
    private val uyku = Runnable { duyamadim() }

    private fun taniyiciKapat() {
        ana.removeCallbacks(dinlemeyeBasla)
        oturum++
        komut?.destroy()
        komut = null
    }

    /** Soru açıksa bir kez daha sorar; yoksa uykuya döner. */
    private fun duyamadim() {
        ana.removeCallbacks(uyku)
        taniyiciKapat()
        uyandirmayiKapat()
        if (soruAcik && tekrarHakki > 0) {
            tekrarHakki--
            soyle("Duyamadım, tekrar söyler misin?", "sor", hizli = true)
        } else {
            bekle()
        }
    }

    private fun ayarlar() = getSharedPreferences("tulpar", MODE_PRIVATE)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "DUR") {
            stopSelf()
            return START_NOT_STICKY
        }
        val bildirim = bildirim("Hazırlanıyor...")
        if (Build.VERSION.SDK_INT >= 30) {
            // Konum izni varsa arka planda da "neredeyim" ve acil mesaj çalışsın.
            val konum = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            startForeground(1, bildirim, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                (if (konum) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0))
        } else {
            startForeground(1, bildirim)
        }
        if (model == null && !yukleniyor) {
            hazirla()
        } else if (intent?.action == "VURUS") {
            vurus.ayarla(ayarlar().getBoolean("vurus", false))
        } else if (intent?.action == "ONAY") {
            onayla()
        } else if (intent?.action == "IPTAL") {
            iptal("İptal ettim.")
        } else if (intent?.action == "DINLE" && kayitci.suruyor) {
            kaydiBitir()
        } else if (intent?.action == "TANIT" && model != null) {
            sus()
            if (sesModeli == null) {
                soyle("Ses tanıma modeli yüklenemedi.", hizli = true)
            } else {
                tanitim = mutableListOf()
                soyle("Sesini tanıyacağım. Sessiz bir yerde, beş kez, aralıklı olarak, hey yaver de.", hizli = true)
            }
        } else if (intent?.action == "DINLE" && model != null) {
            sus()
            tanitim = null
            soruAcik = false
            bekleyenCevap = null
            dil = null
            soyle("Efendim", "sor", hizli = true)
        }
        return START_NOT_STICKY
    }

    private fun sus() {
        ana.removeCallbacks(uyku)
        uyandirmayiKapat()
        taniyiciKapat()
        konusmaNo++
        islemNo++
        ses.dur()
        tts.stop()
    }

    private fun hazirla() {
        yukleniyor = true
        ses = Ses(this)
        kilit = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tulpar:dinle").also { it.acquire() }
        tts = TextToSpeech(this) { durum ->
            if (durum != TextToSpeech.SUCCESS) {
                guncelle("Sesli okuma motoru açılamadı.")
                return@TextToSpeech
            }
            tts.language = Locale("tr", "TR")
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    ana.post { sonrasi(id ?: "") }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    ana.post { bekle() }
                }
            })
            StorageService.unpack(this, "model-tr", "model", { m ->
                thread {
                    val kimlik = try {
                        SpeakerModel(StorageService.sync(this, "model-spk", "spk"))
                    } catch (e: Exception) {
                        null
                    }
                    ana.post {
                        if (!kapandi) {
                            sesModeli = kimlik
                            model = m
                            vurus.ayarla(ayarlar().getBoolean("vurus", false))
                            bekle()
                        }
                    }
                }
            }, { e -> guncelle("Model yüklenemedi: ${e.message}") })
        }
    }

    /** İnternetsiz uyandırma dinlemesi. */
    private fun bekle() {
        val m = model ?: return
        if (konusuyor) uyandirmayiKapat()
        if (kapandi || uyandirma != null || kayitci.suruyor) return
        bekleyenCevap = null
        dil = null
        onayModu = false
        soruAcik = false
        ana.removeCallbacks(uyku)
        ana.removeCallbacks(yenidenBekle)
        komutModu = false
        if (susturuldu) ana.postDelayed(sesiAc, 600)
        taniyiciKapat()
        try {
            val r = Recognizer(m, 16000f, UyandirmaSozu.SOZLUK)
            sesModeli?.let { r.setSpeakerModel(it) }
            tanici = r
            uyandirma = Dinleyici(r, this).also { it.basla() }
            val ornek = tanitim
            guncelle(if (ornek == null) "\"Yaver\" demeni bekliyorum"
                else "\"Hey Yaver\" de (${ornek.size}/${SesKimligi.ORNEK})")
        } catch (e: Exception) {
            uyandirmayiKapat()
            guncelle("Mikrofon meşgul, tekrar deneyeceğim.")
            ana.postDelayed(yenidenBekle, 5000)
        }
    }

    private fun uyandirmayiKapat() {
        konusuyor = false
        uyandirma?.dur()
        uyandirma = null
        tanici?.close()
        tanici = null
    }

    private fun kontrol(json: String?, anahtar: String) {
        if (json == null || uyandirma == null) return
        val veri = JSONObject(json)
        val soz = veri.optString(anahtar)
        if (soz.isBlank()) return
        duyulan = if (goster()) soz else ""
        if (konusuyor) {
            if (soz.contains("yaver") && (soz.contains("sus") || soz.contains("dur"))) {
                sus()
                titre()
                bekle()
            }
            return
        }
        if (onayModu) {
            if (anahtar != "text") return
            val kelimeler = soz.split(" ")
            if (kelimeler.contains("iptal") || kelimeler.contains("hayır")) iptal("İptal ettim.")
            else if (kelimeler.contains("onaylıyorum")) {
                if (benimSesim(veri)) onayla() else {
                    onayModu = false
                    uyandirmayiKapat()
                    ekranOnayi()
                }
            }
            return
        }
        if (komutModu) {
            konustu = true
            ana.removeCallbacks(uyku)
            if (anahtar == "text") {
                uyandirmayiKapat()
                islet(soz)
            }
            return
        }
        if (tanitim != null) {
            if (anahtar == "text") ornekEkle(veri)
            return
        }
        // Ses kilidi varken ses izi yalnızca cümle bitince gelir.
        val kilitli = SesKimligi.kayitli(ayarlar())
        if (UyandirmaSozu.gecti(soz) && (!kilitli || anahtar == "text")) {
            if (!kilitli || benimSesim(veri)) {
                uyandirmayiKapat()
                soruAcik = false
                soyle("Efendim", "sor", hizli = true)
            }
        }
    }

    private fun benimSesim(veri: JSONObject): Boolean {
        val v = SesKimligi.vektor(veri)
        val fark = v?.let { SesKimligi.uzaklik(ayarlar(), it) }
        val benim = fark != null && fark <= SesKimligi.sinir(ayarlar())
        if (!benim) {
            val ayrinti = if (goster() && fark != null) " (fark %.2f)".format(fark) else ""
            guncelle("Sesi tanımadım$ayrinti")
        }
        return benim
    }

    private fun ornekEkle(veri: JSONObject) {
        val liste = tanitim ?: return
        if (!UyandirmaSozu.gecti(veri.optString("text"))) return
        val v = SesKimligi.vektor(veri) ?: return
        liste.add(v)
        uyandirmayiKapat()
        if (liste.size >= SesKimligi.ORNEK) {
            SesKimligi.kaydet(ayarlar(), liste)
            tanitim = null
            soyle("Sesini tanıdım. Artık yalnızca sana uyanacağım.", hizli = true)
        } else {
            soyle("${liste.size}", hizli = true)
        }
    }

    override fun onPartialResult(hypothesis: String?) = kontrol(hypothesis, "partial")
    override fun onResult(hypothesis: String?) = kontrol(hypothesis, "text")
    override fun onFinalResult(hypothesis: String?) {}
    override fun onTimeout() {
        uyandirmayiKapat()
        if (onayModu) iptal("Onay gelmedi, iptal ettim.")
        else if (komutModu) duyamadim() else bekle()
    }
    override fun onError(exception: Exception?) {
        uyandirmayiKapat()
        guncelle("Mikrofon meşgul, tekrar deneyeceğim.")
        ana.postDelayed(yenidenBekle, 5000)
    }

    /** Kapalıyken duyulanlar ve cevaplar ne ekranda ne bildirimde görünür. */
    private fun goster() = getSharedPreferences("tulpar", MODE_PRIVATE).getBoolean("goster", false)

    private fun komutDinle() {
        if (kapandi) return
        ana.removeCallbacks(uyku)
        taniyiciKapat()
        uyandirmayiKapat()
        konustu = false
        sonDuyulan = ""
        if (!internetVar()) {
            cevrimdisiDinle()
            return
        }
        sustur(true)
        komutModu = false
        // Önceki tanıyıcı tam kapanmadan yenisi açılırsa "meşgul" hatası verir.
        ana.postDelayed(dinlemeyeBasla, 250)
        guncelle("Dinliyorum...")
    }

    private fun taniyiciBaslat() {
        if (kapandi) return
        val no = ++oturum
        // Tanıyıcı hiç hazır olmazsa da uykuya dönülsün.
        ana.postDelayed(uyku, 10000)
        val dinleyici = object : KomutDinleyici {
            /** Kapatılmış eski tanıyıcıdan geç gelen çağrılar yok sayılır. */
            private fun guncel() = no == oturum

            override fun onReadyForSpeech(params: Bundle?) {
                if (!guncel()) return
                // Titreşim: "şimdi konuş". Bekleme buradan sayılır.
                titre()
                ana.removeCallbacks(uyku)
                ana.postDelayed(uyku, if (soruAcik) 8000 else 5000)
                guncelle("Dinliyorum...")
            }

            override fun onBeginningOfSpeech() {
                if (!guncel()) return
                konustu = true
                ana.removeCallbacks(uyku)
                // Gürültüde sonuç hiç gelmezse takılı kalmasın.
                ana.postDelayed(uyku, 20000)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!guncel()) return
                val soz = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!soz.isNullOrBlank()) {
                    sonDuyulan = soz
                    konustu = true
                }
            }

            override fun onResults(results: Bundle?) {
                if (!guncel()) return
                val soz = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                bitti(if (soz.isNullOrBlank()) sonDuyulan else soz)
            }

            override fun onError(error: Int) {
                if (!guncel()) return
                // Son anda hata olsa da duyulan kısmı kullan.
                if (goster() && sonDuyulan.isBlank()) duyulan = "Tanıma hatası (kod $error)"
                bitti(sonDuyulan)
            }

            private fun bitti(soz: String) {
                ana.removeCallbacks(uyku)
                taniyiciKapat()
                if (soz.isBlank()) duyamadim() else islet(soz)
            }

            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
        komut = SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(dinleyici)
            it.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, dil?.second ?: "tr-TR")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            )
        }
    }

    private fun internetVar(): Boolean {
        val c = getSystemService(ConnectivityManager::class.java)
        return c.getNetworkCapabilities(c.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    /** İnternet yokken komutu da telefondaki modelle dinler. */
    private fun cevrimdisiDinle() {
        val m = model ?: return
        try {
            val r = Recognizer(m, 16000f)
            tanici = r
            komutModu = true
            ana.postDelayed(uyku, 5500)
            titre()
            uyandirma = Dinleyici(r, this).also { it.basla(15000) }
            guncelle("Dinliyorum (internetsiz)...")
        } catch (e: Exception) {
            bekle()
        }
    }

    private fun islet(soz: String) {
        val cevapBekleyen = bekleyenCevap
        bekleyenCevap = null
        val yabanci = dil
        dil = null
        soruAcik = false
        tekrarHakki = 1
        duyulan = if (goster()) soz else ""
        sonCevap = null
        if (soz.lowercase(Locale("tr", "TR")).trim() in listOf("iptal", "vazgeç", "boş ver")) return de("İptal ettim.")
        if (yabanci != null) return cevir(yabanci.first, soz)
        if (cevapBekleyen != null) return cevapBekleyen(soz)
        Metinler.bul(soz.lowercase(Locale("tr", "TR")))?.let {
            sonCevap = it
            soyle(it.metin, hizli = true)
            return
        }
        if (komutlar.dene(soz)) return
        val s = soz.lowercase(Locale("tr", "TR"))
        Hesap.coz(Sayilar.cevir(s))?.let {
            soyle(it, hizli = true)
            return
        }
        if (alarmKomutu(soz)) return
        if (Regex("saat kaç(?!\\p{L})").containsMatchIn(s)) {
            soyle("Saat " + SimpleDateFormat("HH:mm", Locale("tr", "TR")).format(Date()), hizli = true)
            return
        }
        if (Regex("bugün(ün)? tarih|^tarih ne|günlerden ne|bugün günlerden|bugün ayın kaçı").containsMatchIn(s)) {
            soyle(SimpleDateFormat("d MMMM yyyy EEEE", Locale("tr", "TR")).format(Date()))
            return
        }
        if (Regex("(?<!\\p{L})(pil(i|im|in)?|şarj(ı|ım)?)(?!\\p{L})").containsMatchIn(s) && (s.contains("kaç") || s.contains("durum") || s.contains("yüzde"))) {
            val yuzde = getSystemService(BatteryManager::class.java)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            soyle("Pil yüzde $yuzde.", hizli = true)
            return
        }
        if (Beyin.zorMu(soz) && internetVar()) return ortakDusun(soz)
        val rehber = Rehber.bul(s)
        val cevrimici = internetVar()
        guncelle("Düşünüyorum...")
        val beyin = Beyin(getSharedPreferences("tulpar", MODE_PRIVATE))
        val no = ++islemNo
        val uygulama = applicationContext
        thread {
            val yanit = if (cevrimici) beyin.sor(soz) else null
            // Bulut "bilmiyorum" derse küçük modele sorulmaz; uydurma ihtimali daha yüksek.
            val cevap = yanit?.takeUnless { it.metin == Beyin.BILGI_YOK }
                ?: rehber?.let { Yanit(it, "Telefondaki ilk yardım rehberi") }
                ?: yanit
                ?: Yerel.sor(uygulama, soz).takeUnless { Regex("şiir|marş|kıta|sözleri").containsMatchIn(s) }?.let {
                    Yanit("Telefondaki küçük modele göre: $it", "Kaynak yok: telefondaki küçük model, yanılabilir")
                }
                ?: Yanit("Şu an yapay zekâya ulaşamıyorum ve bu konuda telefonda kayıtlı bilgim yok.", "")
            ana.post { if (!kapandi && no == islemNo) yanitla(cevap) }
        }
    }

    /** Zor soru ya da kod: hepsi birlikte düşünür, cevap yazışma ekranına da yazılır. */
    private fun ortakDusun(soz: String) {
        val beyin = Beyin(ayarlar())
        val gecmis = Sohbet.gecmis()
        val mesaj = Sohbet.ekle(soz)
        soyle("Bunu birlikte düşünelim, biraz sürebilir.", "bekleme", hizli = true)
        val no = ++islemNo
        thread {
            val yanit = beyin.konus(gecmis, soz, true) ?: Yanit("Şu an yapay zekâlara ulaşamadım.", "")
            mesaj.yanit = yanit
            Sohbet.haberVer()
            ana.post {
                if (kapandi || no != islemNo) return@post
                val uzun = yanit.metin.contains("```") || yanit.metin.length > 900
                sonCevap = if (uzun) Yanit("Cevabı yazışma ekranına yazdım. Menüden Yazışma'yı aç.", yanit.dayanak)
                    else yanit
                soyle(sonCevap!!.metin, hizli = true)
            }
        }
    }

    /** Cevabın sonu soruysa kullanıcıyı dinlemeye devam eder. */
    private fun yanitla(yanit: Yanit) {
        sonCevap = yanit
        if (yanit.metin.trim().endsWith("?")) {
            soruAcik = true
            soyle(yanit.metin, "sor")
        } else {
            soyle(yanit.metin)
        }
    }

    private fun cevir(dilAdi: String, soz: String) {
        guncelle("Çeviriyorum...")
        val beyin = Beyin(getSharedPreferences("tulpar", MODE_PRIVATE))
        val no = ++islemNo
        thread {
            val cevap = beyin.sor("Şu $dilAdi sözü Türkçeye çevir, yalnızca çeviriyi yaz: $soz")?.metin
                ?: "Çeviri servisine ulaşamadım."
            ana.post { if (!kapandi && no == islemNo) soyle(cevap) }
        }
    }

    /** İnternetsiz çalışan komutlar: "5 dakika sonra ... hatırlat", "saat 7:30 alarm kur". */
    private fun alarmKomutu(soz: String): Boolean {
        val s = Sayilar.cevir(soz.lowercase(Locale("tr", "TR")))
        if (!s.contains("alarm") && !s.contains("hatırlat") && !s.contains("zamanlayıcı")) return false

        val sure = Regex("(\\d+)\\s*(dakika|saat) sonra").find(s)
        val saat = Regex("saat (\\d{1,2})(?:[:. ](\\d{1,2}))?( buçuk)?").find(s)
        val niyet: Intent
        val onay: String
        if (sure != null) {
            val sayi = sure.groupValues[1].toIntOrNull() ?: 0
            val saniye = sayi.toLong() * if (sure.groupValues[2] == "saat") 3600 else 60
            if (saniye !in 1..86400) {
                soyle("Bu süre için zamanlayıcı kuramıyorum.")
                return true
            }
            niyet = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, saniye.toInt())
            onay = "${sure.value} için zamanlayıcı kuruyorum."
        } else if (saat != null) {
            val h = saat.groupValues[1].toInt()
            val d = if (saat.groupValues[3].isNotEmpty()) 30 else saat.groupValues[2].ifEmpty { "0" }.toInt()
            if (h > 23 || d > 59) {
                soyle("Saati anlayamadım.")
                return true
            }
            niyet = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, h)
                .putExtra(AlarmClock.EXTRA_MINUTES, d)
            onay = String.format("Saat %02d:%02d için alarm kuruyorum.", h, d)
        } else {
            soyle("Saati ya da süreyi anlayamadım.")
            return true
        }
        niyet.putExtra(AlarmClock.EXTRA_MESSAGE, soz)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(niyet)
            soyle(onay)
        } catch (e: Exception) {
            soyle("Saat uygulamasında bunu kuramadım.")
        }
        return true
    }

    private fun soyle(metin: String, kimlik: String = "bitti", hizli: Boolean = false) {
        val temiz = Metin.temizle(metin).take(TextToSpeech.getMaxSpeechInputLength())
        sustur(false)
        val no = ++konusmaNo
        guncelle(if (goster()) temiz else "Cevap veriyorum...")
        if (kimlik == "bitti" && temiz.length > 100) susmayiDinle()
        val dogal = getSharedPreferences("tulpar", MODE_PRIVATE).getBoolean("dogal", true)
        if (!dogal || hizli || !internetVar()) {
            telefonSesi(temiz, kimlik)
            return
        }
        thread {
            val oldu = ses.soyle(temiz)
            ana.post {
                if (kapandi || no != konusmaNo) return@post
                if (!oldu) telefonSesi(temiz, kimlik) else sonrasi(kimlik)
            }
        }
    }

    private fun telefonSesi(metin: String, kimlik: String) {
        val secili = getSharedPreferences("tulpar", MODE_PRIVATE).getString("ses", "")
        tts.voices?.firstOrNull { it.name == secili }?.let { tts.voice = it }
        tts.setPitch(0.8f)
        if (tts.speak(metin, TextToSpeech.QUEUE_FLUSH, null, kimlik) != TextToSpeech.SUCCESS) bekle()
    }

    private fun titre() {
        getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
    }
    private fun bildirim(metin: String): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("tulpar", "Yaver", NotificationManager.IMPORTANCE_LOW)
        )
        val dur = PendingIntent.getService(
            this, 0, Intent(this, TulparServisi::class.java).setAction("DUR"),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, "tulpar")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Yaver")
            .setContentText(metin)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Durdur", dur).build())
            .build()
    }

    private fun guncelle(metin: String) {
        durum = metin
        if (!kapandi) getSystemService(NotificationManager::class.java).notify(1, bildirim(metin))
    }

    override fun onDestroy() {
        kapandi = true
        sustur(false)
        ana.removeCallbacks(uyku)
        ana.removeCallbacks(yenidenBekle)
        ana.removeCallbacks(dinlemeyeBasla)
        sonCevap = null
        durum = "Kapalı"
        ana.removeCallbacks(kayitSonu)
        ana.removeCallbacks(onaySuresi)
        kayitci.bitir()
        vurus.ayarla(false)
        uyandirmayiKapat()
        komut?.destroy()
        if (::tts.isInitialized) tts.shutdown()
        if (::ses.isInitialized) ses.dur()
        model?.close()
        sesModeli?.close()
        kilit?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
