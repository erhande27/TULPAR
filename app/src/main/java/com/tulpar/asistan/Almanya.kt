package com.tulpar.asistan

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.telephony.SmsManager
import java.util.Locale

/** Almanya yoldaşı: tır rotası, konum, acil yardım, yakındaki yerler, hazır Almanca cümleler. */
class Almanya(private val y: TulparServisi) {

    companion object {
        /** Türkçesi ve yüksek sesle okunacak Almancası. İnternetsiz çalışır. */
        val KALIPLAR = listOf(
            "Almanca bilmiyorum, yavaş konuşur musunuz?" to "Ich spreche kein Deutsch. Können Sie bitte langsam sprechen?",
            "Bana yazar mısınız?" to "Können Sie mir das bitte aufschreiben?",
            "Ben tır şoförüyüm." to "Ich bin LKW-Fahrer.",
            "Ehliyetim ve yük evraklarım burada." to "Hier sind mein Führerschein und die Frachtpapiere.",
            "Nerede boşaltacağım?" to "Wo soll ich abladen?",
            "Nerede yükleyeceğim?" to "Wo soll ich laden?",
            "Hangi rampa?" to "An welcher Rampe?",
            "Nerede park edip gecelebilirim?" to "Wo kann ich parken und übernachten?",
            "Aracım arızalandı." to "Ich habe eine Panne.",
            "Kaza oldu, polisi arayın." to "Es gab einen Unfall. Bitte rufen Sie die Polizei.",
            "Ambulans çağırın." to "Bitte rufen Sie einen Krankenwagen.",
            "Kronik hastalığım var, doktora ihtiyacım var." to "Ich habe eine chronische Krankheit. Ich brauche einen Arzt.",
            "En yakın eczane nerede?" to "Wo ist die nächste Apotheke?",
            "Teşekkür ederim, hoşça kalın." to "Vielen Dank. Auf Wiedersehen."
        )

        private val YERLER = listOf(
            "tır park|tir park|otopark|park yeri|dinlenme" to ("LKW Parkplatz Autohof" to "tır park yerlerini"),
            "benzin|mazot|akaryakıt" to ("LKW Tankstelle" to "akaryakıt istasyonlarını"),
            "tamirci|servis|lastik" to ("LKW Werkstatt" to "tır servislerini"),
            "market" to ("Aldi Lidl Penny Netto" to "uygun fiyatlı marketleri"),
            "eczane" to ("Apotheke" to "eczaneleri"),
            "hastane|doktor" to ("Krankenhaus Arzt" to "hastane ve doktorları"),
            "cami|mescit" to ("Moschee" to "camileri"),
            "türk (market|lokanta|restoran)" to ("türkischer Supermarkt Restaurant" to "Türk market ve lokantalarını")
        )

        private fun paket(c: Context): Pair<String, String>? {
            val pm = c.packageManager
            val niyet = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val uygulamalar = pm.queryIntentActivities(niyet, 0)
                .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            for (aranan in listOf("go expert", "sygic truck", "tomtom", "truck")) {
                uygulamalar.firstOrNull { it.first.lowercase(Locale.ROOT).contains(aranan) }?.let { return it }
            }
            return null
        }

        /** Adrese rota açar; ne yaptığını anlatan cümleyi döndürür. */
        fun rotaAc(c: Context, adres: String): String {
            val ayar = c.getSharedPreferences("tulpar", Context.MODE_PRIVATE)
            fun ac(n: Intent) = try {
                c.startActivity(n.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (e: Exception) {
                false
            }
            val google = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(adres)))
            if (!ayar.getBoolean("tirci", false)) {
                return if (ac(google)) "$adres için rota açıyorum." else "Harita uygulamasını açamadım."
            }
            // Tır modunda araba rotası verilmez: alçak köprü ve ağırlık yasaklarını bilmez.
            val (ad, pkt) = paket(c)
                ?: return "Tır navigasyonu bulamadım. Google Haritalar köprü yüksekliğini bilmediği için açmıyorum. " +
                    "TomTom GO Expert ya da Sygic Truck kur."
            c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adres", adres))
            val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(adres))).setPackage(pkt)
            if (ac(geo)) return "$ad ile $adres açılıyor. Yola çıkmadan adresi kontrol et."
            val baslat = c.packageManager.getLaunchIntentForPackage(pkt)
            return if (baslat != null && ac(baslat)) "$ad açıldı. Adresi kopyaladım, arama kutusuna yapıştır."
            else "$ad açılamadı."
        }
    }

    private val ayar get() = y.getSharedPreferences("tulpar", Context.MODE_PRIVATE)

    fun dene(s: String): Boolean {
        fun gecer(k: String) = Regex(k).containsMatchIn(s)
        if (s.length < 45 && gecer("(?<!\\p{L})(imdat|acil durum|acil yardım|kaza yaptım|kaza geçirdim)") &&
            !gecer("nasıl|nedir|ne yapılır|numara")
        ) {
            acil()
            return true
        }
        if (gecer("neredeyim|konumum ne|hangi (şehirde|yoldayım)|şu an nerede(yim|yiz)")) {
            neredeyim()
            return true
        }
        if (gecer("almanca (kart|kalıp|cümle)|acil almanca")) {
            baslat(Intent(y, MainActivity::class.java).putExtra("almanca", true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                "Almanca cümleleri açıyorum. Birine dokun, ben okuyayım.")
            return true
        }
        if (gecer("(?<!\\p{L})(depoya|işe|iş yerine|şirkete)(?!\\p{L}).*(rota|götür|yol tarifi|navigasyon)")) {
            val adres = ayar.getString("depo", "").orEmpty()
            y.de(if (adres.isBlank()) "Depo adresin kayıtlı değil. Menüden Ben ve ailem bölümüne yaz."
                else rotaAc(y, adres))
            return true
        }
        if (gecer("en yakın|yakınımda|yakındaki|yakınlarda|yakında .*(var|bul|göster)")) {
            val yer = YERLER.reversed().firstOrNull { gecer("(?<!\\p{L})(${it.first})") } ?: return false
            val (sorgu, ad) = yer.second
            baslat(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(sorgu))),
                "Yakındaki $ad haritada açıyorum.")
            return true
        }
        return false
    }

    private fun baslat(n: Intent, onay: String) {
        try {
            y.startActivity(n.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            y.de(onay)
        } catch (e: Exception) {
            y.de("Bu telefonda bunu açamadım.")
        }
    }

    private fun konumIzni() =
        y.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Taze konumu 8 saniye bekler; gelmezse son bilinen (en fazla 10 dakikalık) konumu kullanır. */
    private fun konumAl(devam: (Location?) -> Unit) {
        if (!konumIzni()) return devam(null)
        try {
            val lm = y.getSystemService(LocationManager::class.java)
            fun son() = lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }
                .filter { System.currentTimeMillis() - it.time < 10 * 60 * 1000 }
                .maxByOrNull { it.time }
            val saglayici = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { lm.isProviderEnabled(it) }
            if (Build.VERSION.SDK_INT < 30 || saglayici.isEmpty()) return devam(son())
            var bitti = false
            val iptal = CancellationSignal()
            val ana = android.os.Handler(y.mainLooper)
            fun ver(k: Location?) {
                if (bitti) return
                bitti = true
                iptal.cancel()
                devam(k ?: son())
            }
            ana.postDelayed({ ver(null) }, 8000)
            // Ağ konumu hızlı, GPS açık alanda daha kesin: ilk gelen kullanılır.
            saglayici.forEach { p -> lm.getCurrentLocation(p, iptal, y.mainExecutor) { if (it != null) ver(it) } }
        } catch (e: SecurityException) {
            devam(null)
        }
    }

    private fun harita(k: Location) =
        String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", k.latitude, k.longitude)

    private fun neredeyim() {
        if (!konumIzni()) return y.de("Konum izni yok. Ayarlardan telefon izinlerini ver.")
        konumAl { k ->
            if (k == null) {
                y.de("Konumunu alamadım. Telefonun konumunu aç.")
            } else {
                y.arkada {
                    val adres = try {
                        @Suppress("DEPRECATION")
                        Geocoder(y, Locale("tr", "TR")).getFromLocation(k.latitude, k.longitude, 1)
                            ?.firstOrNull()?.getAddressLine(0)
                    } catch (e: Exception) {
                        null
                    }
                    Yanit(adres?.let { "Şu an buradasın: $it." }
                        ?: "Adresi çözemedim ama konumunu aldım, aşağıdan haritada aç.",
                        "Telefonun konumu, yaklaşık ${k.accuracy.toInt()} metre hata payı",
                        listOf(Kaynak("Haritada aç", harita(k))))
                }
            }
        }
    }

    private fun acil() {
        val numara = ayar.getString("acilNo", "").orEmpty()
        val cevir = Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))
        if (numara.isBlank() || y.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            baslat(cevir, "Yüz on iki'yi açıyorum, arama tuşuna bas.")
            return
        }
        konumAl { k ->
            val yazi = "ACIL: Yardima ihtiyacim var. " + (k?.let { "Konumum: ${harita(it)}" } ?: "Konum alinamadi.")
            y.onayIste("Tehlikedeysen hemen 112'yi ara. Yakınına acil mesajı gönderilecek", false) {
                try {
                    @Suppress("DEPRECATION")
                    val sms = SmsManager.getDefault()
                    sms.sendMultipartTextMessage(numara, null, sms.divideMessage(yazi), null, null)
                    baslat(cevir, "Mesajı gönderime verdim. Yüz on iki için arama tuşuna bas.")
                } catch (e: Exception) {
                    baslat(cevir, "Mesaj gitmedi. Yüz on iki için arama tuşuna bas.")
                }
            }
        }
    }
}
