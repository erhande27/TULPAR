package com.tulpar.asistan

import android.Manifest
import android.content.ClipData
import android.content.ContentUris
import android.os.Build
import android.app.SearchManager
import android.media.AudioManager
import android.view.KeyEvent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.SmsManager
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private data class Kisi(val ad: String, val numara: String)

/** Telefon işleri. Hepsi telefonda ayrıştırılır; kişi ve mesajlar yapay zekâya gönderilmez. */
class Komutlar(private val y: TulparServisi) {

    private val tr = Locale("tr", "TR")
    private val aylar = listOf("ocak", "şubat", "mart", "nisan", "mayıs", "haziran",
        "temmuz", "ağustos", "eylül", "ekim", "kasım", "aralık")
    private val diller = mapOf("ingilizce" to "en-US", "almanca" to "de-DE", "fransızca" to "fr-FR",
        "arapça" to "ar-SA", "rusça" to "ru-RU", "ispanyolca" to "es-ES")

    private val almanya by lazy { Almanya(y) }

    /** Komut tanındıysa true döner. */
    fun dene(soz: String): Boolean {
        val s = soz.lowercase(tr).replace('’', '\'').trim()
        // Kelime başından eşleşir: "kaç" içindeki "aç" komut sayılmaz.
        fun var_(vararg k: String) = k.any { Regex("(?<!\\p{L})" + Regex.escape(it.trim())).containsMatchIn(s) }
        // Fiiller tam kelime olmalı: "açıkla" ya da "yakın" ışığı yakmasın.
        fun fiil(vararg k: String) = k.any { Regex("(?<!\\p{L})$it(ar mısın|ır mısın|sana|sene|ın|in)?(?!\\p{L})").containsMatchIn(s) }

        val dil = diller.keys.firstOrNull { s.contains(it) }
        if (dil != null && (var_("dinle") || s.contains("${dil}den") || s.contains("${dil}dan"))) {
            y.yabanciDinle(dil, diller.getValue(dil))
            return true
        }
        if (Regex("ne dinliyorum|bu (şarkı|müzik|parça)\\p{L}* (ne|hangi|kim)|hangi şarkı|şarkıyı (bul|tanı)|çalan (ne|şarkı)")
                .containsMatchIn(s)) {
            sarkiTani()
            return true
        }
        if (Regex("(sohbet|yazışma)\\p{L}*( ekranı\\p{L}*)? aç").containsMatchIn(s)) {
            ac(Intent(y, SohbetActivity::class.java), "Yazışma ekranını açıyorum.")
            return true
        }
        if (almanya.dene(s)) return true
        if (gunlukKomut(s, soz)) return true
        val gorselSozu = var_("görsel", "resim", "resm", "fotoğraf")
        val gosterIstegi = Regex("(?<!\\p{L})(göster|gösterir misin|bul|bulur musun|getir)(?!\\p{L})").containsMatchIn(s)
        if (gorselSozu && gosterIstegi) {
            gorsel(s)
            return true
        }
        if ((gorselSozu || var_("ekran görüntü")) && (var_("paylaş", "gönder", "yolla") || fiil("at"))) {
            fotografGonder(s)
            return true
        }
        val muzikSozu = var_("müzik", "müziğ", "şarkı", "türkü")
        if (muzikSozu && fiil("durdur", "kapat", "sustur")) {
            medyaTusu(KeyEvent.KEYCODE_MEDIA_PAUSE, "Durdurdum.")
            return true
        }
        if (var_("sonraki şarkı", "sıradaki şarkı", "şarkıyı geç")) {
            medyaTusu(KeyEvent.KEYCODE_MEDIA_NEXT, "Geçiyorum.")
            return true
        }
        val calIstegi = Regex("(?<!\\p{L})(çal|çalar mısın|çalsana|dinlet|oynat)$").containsMatchIn(s.trimEnd('.', '?', '!'))
        if ((calIstegi && !var_("alarm", "zil")) || (muzikSozu && fiil("aç", "başlat"))) {
            muzik(s)
            return true
        }
        when {
            var_("ışığı", "ışık", "fener") && fiil("yak", "aç") -> isik(true)
            var_("ışığı", "ışık", "fener") && fiil("söndür", "kapat") -> isik(false)
            var_("kamera") && fiil("aç") -> ac(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Kamerayı açıyorum.")
            var_("hesap makine") && fiil("aç") ->
                ac(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR), "Hesap makinesini açıyorum.")
            var_("ses kayd") -> {
                val dk = Regex("(\\d+) dakika").find(Sayilar.cevir(s))?.groupValues?.get(1)?.toIntOrNull() ?: 1
                y.kayit(dk.coerceIn(1, 30))
            }
            var_("rota", "yol tarifi", "navigasyon") -> rota(s)
            var_("konum") && fiil("aç", "kapat") ->
                ac(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS), "Konumu ben değiştiremem, ayarını açıyorum.")
            var_("toplu") && var_("sms", "mesaj") -> topluSms()
            var_("whatsapp", "vatsap") -> mesaj(s, soz, true)
            var_("sms", "mesaj") && (var_("yaz", "gönder", "yolla") || fiil("at")) -> mesaj(s, soz, false)
            var_("doğum günü") && var_("ekle", "kaydet", "takvim") -> takvim(s, true)
            var_("toplantı", "takvim") && var_("ekle", "düzenle", "oluştur", "kaydet", "ayarla") -> takvim(s, false)
            s.endsWith(" ara") -> return ara(s.removeSuffix(" ara"))
            else -> return false
        }
        return true
    }

    private fun izinli(izin: String): Boolean {
        val var_ = y.checkSelfPermission(izin) == PackageManager.PERMISSION_GRANTED
        if (!var_) y.de("Bunun için izin gerekiyor. Ayarlardan telefon izinlerini ver.")
        return var_
    }

    private fun ac(niyet: Intent, onay: String) {
        try {
            y.startActivity(niyet.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            y.de(onay)
        } catch (e: Exception) {
            y.de("Bu telefonda bunu açamadım.")
        }
    }

    private fun isik(acik: Boolean) {
        try {
            val kamera = y.getSystemService(CameraManager::class.java)
            val id = kamera.cameraIdList.first {
                kamera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            kamera.setTorchMode(id, acik)
            y.de(if (acik) "Işığı yaktım." else "Işığı söndürdüm.")
        } catch (e: Exception) {
            y.de("Işığı kullanamadım.")
        }
    }

    /** Günaydın özeti, takvim sorma, hava ve notlar. */
    private fun gunlukKomut(s: String, ham: String): Boolean {
        fun gecer(k: String) = Regex(k).containsMatchIn(s)
        val gun = if (s.contains("yarın")) 1 else 0
        val notAl = Regex("(?<!\\p{L})(şunu |bunu )?(not al|not et)(?!\\p{L})").find(s)
        when {
            notAl != null -> {
                val kalan = if (s.length == ham.trim().length) ham.trim().removeRange(notAl.range) else s.removeRange(notAl.range)
                notAlindi(kalan.trim(' ', ':', ',', '.'))
            }
            gecer("notlar(ım)?(ı)? (oku|söyle|neler)|notlarım ne") -> {
                val n = Gunluk.notlar(y)
                y.de(if (n.isEmpty()) "Kayıtlı notun yok." else n.takeLast(10).joinToString(". "))
            }
            gecer("notlar(ım)?(ı)? (sil|temizle)") ->
                y.onayIste("Bütün notlar silinecek", true) { Gunluk.notlariSil(y); y.de("Notları sildim.") }
            gecer("(mesaj|bildirim|mail|gmail|e-?posta)\\p{L}* .*(oku|kontrol et)|(mesaj|bildirim|mail)\\p{L}* var mı|" +
                "kim yazmış|bana kim yazdı") ->
                y.de("Bildirim okuma kapalı: telefonun güvenliği bu izni isteyen uygulamayı kurdurmuyor.")
            s.startsWith("günaydın") && s.length < 25 -> gunaydin()
            gecer("ne işim var|(bugün|yarın) ne(ler)? var|takvim(im)?de ne|toplantım (var mı|ne zaman)") -> {
                if (izinli(Manifest.permission.READ_CALENDAR)) y.de(Gunluk.takvim(y, gun))
            }
            gecer("şehrimi değiştir") -> sehirSor { y.de("Tamam, şehrin $it.") }
            gecer("^((bugün|yarın) )?hava( durumu)?( nasıl| ne)?( (bugün|yarın))?[?.]?$") -> {
                val sehir = y.getSharedPreferences("tulpar", Context.MODE_PRIVATE).getString("sehir", "").orEmpty()
                if (sehir.isBlank()) sehirSor { havaSoyle(it, gun) } else havaSoyle(sehir, gun)
            }
            else -> return false
        }
        return true
    }

    private fun notAlindi(metin: String) {
        if (metin.isBlank()) {
            y.sorCevap("Ne not alayım?") {
                Gunluk.notEkle(y, it)
                y.de("Not aldım.")
            }
            return
        }
        Gunluk.notEkle(y, metin)
        y.de("Not aldım.")
    }

    private fun sehirSor(devam: (String) -> Unit) {
        y.sorCevap("Hangi şehirdesin?") {
            val sehir = it.trim().trimEnd('.')
            y.getSharedPreferences("tulpar", Context.MODE_PRIVATE).edit().putString("sehir", sehir).apply()
            devam(sehir)
        }
    }

    private fun havaSoyle(sehir: String, gun: Int) = y.arkada {
        Yanit(Gunluk.hava(sehir, gun) ?: "Hava durumunu şu an alamadım.", "Open-Meteo",
            listOf(Kaynak("open-meteo.com", "https://open-meteo.com")))
    }

    private fun gunaydin() {
        val sehir = y.getSharedPreferences("tulpar", Context.MODE_PRIVATE).getString("sehir", "").orEmpty()
        if (sehir.isBlank()) {
            sehirSor { gunaydin() }
            return
        }
        val takvimIzni = y.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        y.arkada {
            val haberler = Gunluk.haberler()
            val parcalar = listOfNotNull(
                "Günaydın. Bugün " + java.text.SimpleDateFormat("d MMMM EEEE", tr).format(java.util.Date()) + ".",
                Gunluk.hava(sehir) ?: "Hava durumunu alamadım.",
                if (takvimIzni) Gunluk.takvim(y, 0) else "Takvim izni verilmediği için programını bilmiyorum.",
                if (haberler.isEmpty()) "Haberleri alamadım."
                else "Öne çıkan haberler: " + haberler.joinToString(". ") { it.baslik.substringBeforeLast(" - ") } + "."
            )
            Yanit(parcalar.joinToString(" "), "Hava: Open-Meteo. Haberler: Google Haberler", haberler)
        }
    }

    private fun galeriIzni() =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE

    /** Son çekilen fotoğrafı (ya da son ekran görüntüsünü) WhatsApp'ta kişiye hazırlar. */
    private fun fotografGonder(s: String) {
        if (!izinli(Manifest.permission.READ_CONTACTS) || !izinli(galeriIzni())) return
        val ekran = s.contains("ekran görüntü")
        val ad = s.replace(Regex("(whatsapp|vatsap)('?[td][ea]n)?"), " ")
            .replace(Regex("(?<!\\p{L})(ekran görüntü\\p{L}*|görsel\\p{L}*|resim\\p{L}*|resm\\p{L}+|fotoğraf\\p{L}*|" +
                "en|son|çektiğim|galerideki|galeriden|paylaş\\p{L}*|gönder|yolla|at|bir|lütfen)(?!\\p{L})"), " ")
            .replace(Regex("[.?!,]"), "").trim().replace(Regex("\\s+"), " ")
        if (ad.isBlank()) {
            y.sorCevap("Kime?") { fotografGonder("$s ${it.lowercase(tr)}") }
            return
        }
        val kisi = tekKisi(ad) ?: return
        val foto = sonFoto(ekran)
        if (foto == null) {
            y.de(if (ekran) "Ekran görüntüsü bulamadım." else "Fotoğraf bulamadım.")
            return
        }
        var no = kisi.numara.filter { it.isDigit() }
        if (no.length == 11 && no.startsWith("0")) no = "9$no" else if (no.length == 10) no = "90$no"
        val niyet = Intent(Intent.ACTION_SEND)
            .setType("image/*")
            .putExtra(Intent.EXTRA_STREAM, foto)
            .putExtra("jid", "$no@s.whatsapp.net")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        niyet.clipData = ClipData.newRawUri("foto", foto)
        for (paket in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try {
                y.startActivity(niyet.setPackage(paket))
                y.de("${kisi.ad} için hazırladım. Kontrol edip gönder tuşuna sen bas.")
                return
            } catch (e: Exception) {
                // Bu WhatsApp sürümü yok; diğerini dene.
            }
        }
        y.de("WhatsApp'ı açamadım.")
    }

    private fun sonFoto(ekran: Boolean): Uri? {
        val adres = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val sirala = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        fun ilk(kosul: String?): Uri? = y.contentResolver.query(
            adres, arrayOf(MediaStore.Images.Media._ID), kosul, null, sirala
        )?.use { if (it.moveToFirst()) ContentUris.withAppendedId(adres, it.getLong(0)) else null }
        val klasor = "bucket_display_name"
        return if (ekran) ilk("$klasor='Screenshots'") else ilk("$klasor='Camera'") ?: ilk(null)
    }

    /** Çalan şarkıyı Google'ın (olmazsa Shazam'ın) tanıma ekranına buldurur. */
    private fun sarkiTani() {
        val niyetler = listOf(
            Intent("com.google.android.googlequicksearchbox.MUSIC_SEARCH")
                .setPackage("com.google.android.googlequicksearchbox"),
            Intent("com.shazam.android.intent.actions.START_TAGGING").setPackage("com.shazam.android")
        )
        for (niyet in niyetler) {
            try {
                y.startActivity(niyet.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                // Konuşmadan çekil ki şarkı duyulsun.
                y.mikrofonuBirak(20000)
                return
            } catch (e: Exception) {
                // Bu uygulama yok; sıradakini dene.
            }
        }
        y.de("Şarkı tanıma uygulaması bulamadım. Shazam kurarsan bulabilirim.")
    }

    /** İstenen görselleri Google Görseller'de açar. */
    private fun gorsel(s: String, soruldu: Boolean = false) {
        val aranan = s.replace(Regex("(?<!\\p{L})(görsel\\p{L}*|resim\\p{L}*|resm\\p{L}+|fotoğraf\\p{L}*|göster|gösterir misin|" +
            "bul|bulur musun|getir|bana|bir|biraz|lütfen|internetten)(?!\\p{L})"), " ")
            .replace(Regex("[.?!,]"), "").trim().replace(Regex("\\s+"), " ")
        if (aranan.isBlank()) {
            if (soruldu) y.de("Neyin görselini istediğini anlayamadım.")
            else y.sorCevap("Neyin görselini istersin?") { gorsel(it.lowercase(tr), true) }
            return
        }
        ac(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?tbm=isch&q=" + Uri.encode(aranan))),
            "$aranan görsellerini açıyorum.")
    }

    /** İstenen parçayı müzik uygulamasında arayıp çaldırır. */
    private fun muzik(s: String, soruldu: Boolean = false) {
        val youtube = s.contains("youtube") && !s.contains("youtube music") && !s.contains("youtube müzik")
        val spotify = s.contains("spotify")
        val atilacak = "youtube music|youtube müzik|youtube|spotify|müzik|müziği|şarkı|şarkısı|şarkısını|şarkılar|" +
            "şarkıları|şarkılarını|türkü|türküsü|türküsünü|türküler|aç|açar mısın|çal|çalar mısın|çalsana|dinlet|" +
            "oynat|başlat|bana|bir|biraz|lütfen|dinlemek istiyorum"
        val aranan = s.replace(Regex("(youtube|spotify)( music| müzik)?'?[td][ea]n?(?!\\p{L})"), " ")
            .replace(Regex("(?<!\\p{L})($atilacak)(?!\\p{L})"), " ")
            .replace(Regex("'[td][ea]n(?!\\p{L})"), "")
            .replace(Regex("[.?!,]"), "")
            .trim().replace(Regex("\\s+"), " ")
        if (aranan.isBlank() && !soruldu) {
            y.sorCevap("Ne dinlemek istersin?") { muzik(it.lowercase(tr), true) }
            return
        }
        val sorgu = aranan.ifBlank { "türkçe müzik" }
        fun cal(paket: String) = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .setPackage(paket)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .putExtra(SearchManager.QUERY, sorgu)
        val ytMusic = cal("com.google.android.apps.youtube.music") to "$sorgu çalıyorum."
        val spo = cal("com.spotify.music") to "$sorgu çalıyorum."
        val yt = Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube")
            .putExtra(SearchManager.QUERY, sorgu) to "YouTube'da $sorgu aradım, birine dokun."
        val web = Intent(Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(sorgu))) to
            "$sorgu için arama sayfasını açtım."
        val sira = when {
            youtube -> listOf(yt, web)
            spotify -> listOf(spo, ytMusic, web)
            else -> listOf(ytMusic, spo, yt, web)
        }
        for ((niyet, onay) in sira) {
            try {
                y.startActivity(niyet.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                y.de(onay)
                return
            } catch (e: Exception) {
                // Bu uygulama yok; sıradakini dene.
            }
        }
        y.de("Müzik açabileceğim bir uygulama bulamadım.")
    }

    private fun medyaTusu(tus: Int, onay: String) {
        val am = y.getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, tus))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, tus))
        y.de(onay)
    }

    private fun rota(s: String) {
        // "ankara'ya rota oluştur" -> "ankara"
        var yer = s.substringBefore(" rota").substringBefore(" yol tarifi").substringBefore(" navigasyon")
        if (yer == s) yer = ""
        yer = yer.replace(Regex("^konumu? aç(ıp| ve)? "), "")
        yer = yer.replace(Regex("'y?[ea]$"), "").replace(Regex("(?<=[aeıioöuü])y[ea]$"), "").trim()
        if (yer.isBlank()) {
            y.sorCevap("Nereye?") { rota("$it rota") }
            return
        }
        y.de(Almanya.rotaAc(y, yer))
    }

    private fun sade(m: String) = m.lowercase(tr).replace(Regex("[^\\p{L}\\p{N} ]"), "").trim()

    /** "ahmet'e", "ayşeye", "annemi" gibi ekli adları rehberde arar. */
    private fun bul(ham: String): List<Kisi> {
        val ad = sade(ham.substringBefore('\''))
        val adaylar = listOf(ad, ad.replace(Regex("y?[eaıiuü]$"), ""), ad.replace(Regex("n?[eaıiuü]$"), ""))
            .filter { it.length >= 2 }.distinct()
        val rehber = mutableListOf<Kisi>()
        y.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use {
            while (it.moveToNext()) {
                val n = it.getString(0) ?: continue
                val no = it.getString(1) ?: continue
                rehber.add(Kisi(n, no.filter { c -> c.isDigit() || c == '+' }))
            }
        }
        for (aday in adaylar) {
            val tam = rehber.filter { sade(it.ad) == aday }
            if (tam.isNotEmpty()) return tam.distinctBy { it.numara.takeLast(10) }
        }
        for (aday in adaylar) {
            val bas = rehber.filter { sade(it.ad).startsWith("$aday ") }
            if (bas.isNotEmpty()) return bas.distinctBy { it.numara.takeLast(10) }
        }
        return emptyList()
    }

    /** Tek kişi bulunamazsa nedenini söyler. */
    private fun tekKisi(ham: String): Kisi? {
        val k = bul(ham)
        if (k.size == 1) return k[0]
        y.de(if (k.isEmpty()) "Rehberde $ham bulamadım."
            else "Birden fazla kayıt var: ${k.take(3).joinToString { it.ad + " sonu " + it.numara.takeLast(2) }}. Tam adını söyle.")
        return null
    }

    private fun sonu(k: Kisi) = k.numara.takeLast(4).toList().joinToString(" ")

    private fun mesaj(s: String, ham: String, whatsapp: Boolean) {
        if (!izinli(Manifest.permission.READ_CONTACTS)) return
        val anahtar = Regex("(whatsapp|vatsap)('?t[ea]n)?|kısa mesaj|mesaj|sms")
        val ilk = anahtar.find(s) ?: return
        var ad = s.substring(0, ilk.range.first).replace(Regex("\\bkısa\\b"), "").trim()
        var metin = ""
        Regex("\\b(yaz|gönder|yolla|at)\\b[ :,]*").findAll(s).firstOrNull { it.range.first > ilk.range.first }?.let {
            metin = ham.substring(minOf(it.range.last + 1, ham.length)).trim()
            // "whatsapp'tan ahmet'e yaz" sırasında ad anahtar kelimeden sonradır.
            if (ad.isBlank()) ad = s.substring(ilk.range.last + 1, it.range.first).trim()
        }
        if (ad.isBlank()) {
            y.sorCevap("Kime?") { mesaj("$it mesaj yaz", "$it mesaj yaz", whatsapp) }
            return
        }
        val kisi = tekKisi(ad) ?: return
        fun gonder(yazi: String) {
            if (whatsapp) {
                var no = kisi.numara.filter { it.isDigit() }
                if (no.length == 11 && no.startsWith("0")) no = "9$no" else if (no.length == 10) no = "90$no"
                ac(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$no?text=" + Uri.encode(yazi))),
                    "${kisi.ad} için mesajı yazdım. Gönder tuşuna sen bas.")
            } else if (izinli(Manifest.permission.SEND_SMS)) {
                y.onayIste("${kisi.ad}, numara sonu ${sonu(kisi)}. Mesaj: $yazi", false) { sms(listOf(kisi), yazi) }
            }
        }
        if (metin.isBlank()) y.sorCevap("Ne yazayım?") { gonder(it) } else gonder(metin)
    }

    private fun topluSms() {
        if (!izinli(Manifest.permission.READ_CONTACTS) || !izinli(Manifest.permission.SEND_SMS)) return
        y.sorCevap("Kimlere? İsimleri ve diyerek ayır.") { isimler ->
            val kisiler = mutableListOf<Kisi>()
            for (ad in isimler.lowercase(tr).split(Regex("\\s+ve\\s+|,")).filter { it.isNotBlank() }) {
                kisiler.add(tekKisi(ad.trim()) ?: return@sorCevap)
            }
            if (kisiler.size > 10) {
                y.de("En fazla on kişiye gönderebilirim.")
                return@sorCevap
            }
            y.sorCevap("Ne yazayım?") { yazi ->
                y.onayIste("Toplu mesaj: ${kisiler.joinToString { it.ad }}. Mesaj: $yazi", true) { sms(kisiler, yazi) }
            }
        }
    }

    private fun sms(kisiler: List<Kisi>, yazi: String) {
        try {
            @Suppress("DEPRECATION")
            val yonetici = SmsManager.getDefault()
            for (k in kisiler) {
                yonetici.sendMultipartTextMessage(k.numara, null, yonetici.divideMessage(yazi), null, null)
            }
            y.de("Mesajı gönderime verdim.")
        } catch (e: Exception) {
            y.de("Mesaj gönderilemedi.")
        }
    }

    private fun ara(ad: String): Boolean {
        if (y.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return false
        if (bul(ad).isEmpty()) return false
        val kisi = tekKisi(ad) ?: return true
        if (izinli(Manifest.permission.CALL_PHONE)) {
            y.onayIste("${kisi.ad}, numara sonu ${sonu(kisi)}, aranacak", false) {
                ac(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(kisi.numara))), "Arıyorum.")
            }
        }
        return true
    }

    private fun takvim(s: String, dogumGunu: Boolean) {
        if (!izinli(Manifest.permission.READ_CALENDAR) || !izinli(Manifest.permission.WRITE_CALENDAR)) return
        val m = Sayilar.cevir(s)
        val tarih = Regex("(\\d{1,2}) (${aylar.joinToString("|")})").find(m)
        val zaman = Calendar.getInstance()
        when {
            tarih != null -> {
                val gun = tarih.groupValues[1].toInt()
                val ay = aylar.indexOf(tarih.groupValues[2])
                val bugun = zaman.get(Calendar.DAY_OF_YEAR)
                zaman.set(zaman.get(Calendar.YEAR), ay, 1)
                if (gun !in 1..zaman.getActualMaximum(Calendar.DAY_OF_MONTH)) {
                    y.de("Böyle bir tarih yok.")
                    return
                }
                zaman.set(Calendar.DAY_OF_MONTH, gun)
                if (zaman.get(Calendar.DAY_OF_YEAR) < bugun) zaman.add(Calendar.YEAR, 1)
            }
            m.contains("yarın") -> zaman.add(Calendar.DAY_OF_MONTH, 1)
            m.contains("bugün") -> {}
            else -> {
                y.sorCevap("Hangi gün? Örneğin beş mart.") { takvim("$s $it", dogumGunu) }
                return
            }
        }
        var baslik = "Toplantı"
        if (dogumGunu) {
            baslik = m.replace(Regex("\\d{1,2} (${aylar.joinToString("|")})('?[dt][ea])?|takvim[ea]?|bilgisi|ekle|kaydet|yarın|bugün|doğum günü(nü)?"), "")
                .trim().replace(Regex("\\s+"), " ")
            if (baslik.isBlank()) {
                y.sorCevap("Kimin doğum günü?") { takvim("$s $it", true) }
                return
            }
            baslik = "$baslik doğum günü"
        } else {
            val saat = Regex("saat (\\d{1,2})(?:[:. ](\\d{2}))?( buçuk)?").find(m)
            val h = saat?.groupValues?.get(1)?.toInt()
            val d = if (saat?.groupValues?.get(3).isNullOrEmpty()) saat?.groupValues?.get(2)?.toIntOrNull() ?: 0 else 30
            if (h == null || h > 23 || d > 59) {
                y.sorCevap("Saat kaçta? Örneğin saat on dört.") { takvim("$s $it", false) }
                return
            }
            zaman.set(Calendar.HOUR_OF_DAY, h)
            zaman.set(Calendar.MINUTE, d)
            zaman.set(Calendar.SECOND, 0)
        }
        val okunan = java.text.SimpleDateFormat(if (dogumGunu) "d MMMM" else "d MMMM EEEE HH:mm", tr).format(zaman.time)
        y.onayIste("Takvime: $baslik, $okunan", false) { kaydet(baslik, zaman, dogumGunu) }
    }

    private fun kaydet(baslik: String, zaman: Calendar, tumGun: Boolean) {
        try {
            var takvimId: Long? = null
            y.contentResolver.query(Calendars.CONTENT_URI, arrayOf(Calendars._ID),
                "${Calendars.CALENDAR_ACCESS_LEVEL}>=${Calendars.CAL_ACCESS_CONTRIBUTOR} AND ${Calendars.VISIBLE}=1",
                null, "${Calendars.IS_PRIMARY} DESC")?.use { if (it.moveToFirst()) takvimId = it.getLong(0) }
            val id = takvimId ?: return y.de("Yazılabilir bir takvim bulamadım.")
            val olay = ContentValues().apply {
                put(Events.CALENDAR_ID, id)
                put(Events.TITLE, baslik)
                if (tumGun) {
                    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
                    utc.clear()
                    utc.set(zaman.get(Calendar.YEAR), zaman.get(Calendar.MONTH), zaman.get(Calendar.DAY_OF_MONTH))
                    put(Events.DTSTART, utc.timeInMillis)
                    put(Events.ALL_DAY, 1)
                    put(Events.EVENT_TIMEZONE, "UTC")
                    put(Events.RRULE, "FREQ=YEARLY")
                    put(Events.DURATION, "P1D")
                } else {
                    put(Events.DTSTART, zaman.timeInMillis)
                    put(Events.DTEND, zaman.timeInMillis + 60 * 60 * 1000)
                    put(Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                }
            }
            val adres = y.contentResolver.insert(CalendarContract.Events.CONTENT_URI, olay)
            y.de(if (adres != null) "Takvime ekledim." else "Takvime ekleyemedim.")
        } catch (e: Exception) {
            y.de("Takvime ekleyemedim.")
        }
    }
}
