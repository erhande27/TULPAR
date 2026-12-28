package com.tulpar.asistan

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract.Instances
import android.util.Xml
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** Takvim, notlar, hava durumu ve haber başlıkları. */
object Gunluk {
    private val tr = Locale("tr", "TR")

    /** gunSonra: 0 bugün, 1 yarın. Takvim izni verilmiş olmalı. */
    fun takvim(context: Context, gunSonra: Int): String {
        val gun = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, gunSonra)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val bas = gun.timeInMillis
        val bit = bas + 24 * 60 * 60 * 1000 - 1
        val adres = Instances.CONTENT_URI.buildUpon()
        // Tüm gün süren kayıtlar UTC tutulduğu için aralık geniş alınıp aşağıda elenir.
        ContentUris.appendId(adres, bas - 14 * 60 * 60 * 1000)
        ContentUris.appendId(adres, bit + 14 * 60 * 60 * 1000)
        val tarih = SimpleDateFormat("yyyyMMdd", tr)
        val utc = SimpleDateFormat("yyyyMMdd", tr).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val istenen = tarih.format(Date(bas))
        val liste = mutableListOf<String>()
        context.contentResolver.query(adres.build(), arrayOf(Instances.TITLE, Instances.BEGIN, Instances.ALL_DAY),
            null, null, "${Instances.BEGIN} ASC")?.use {
            while (it.moveToNext()) {
                val baslik = it.getString(0) ?: "Adsız kayıt"
                val an = it.getLong(1)
                if (it.getInt(2) == 1) {
                    if (utc.format(Date(an)) == istenen) liste.add(baslik)
                } else if (an in bas..bit) {
                    liste.add("saat " + SimpleDateFormat("HH:mm", tr).format(Date(an)) + " " + baslik)
                }
            }
        }
        val gunAdi = if (gunSonra == 0) "Bugün" else "Yarın"
        return if (liste.isEmpty()) "$gunAdi takviminde kayıt yok."
        else "$gunAdi takvimde: " + liste.distinct().take(8).joinToString(". ") + "."
    }

    private fun notDosyasi(context: Context) = File(context.filesDir, "notlar.txt")

    fun notEkle(context: Context, metin: String) {
        notDosyasi(context).appendText(SimpleDateFormat("d MMMM", tr).format(Date()) + ": " +
            metin.replace('\n', ' ') + "\n")
    }

    fun notlar(context: Context): List<String> =
        notDosyasi(context).takeIf { it.exists() }?.readLines()?.filter { it.isNotBlank() }.orEmpty()

    fun notlariSil(context: Context) {
        notDosyasi(context).delete()
    }

    private fun <T> getir(adres: String, oku: (HttpURLConnection) -> T): T? {
        val c = URL(adres).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 4000
            c.readTimeout = 6000
            c.setRequestProperty("User-Agent", "Yaver/2.2")
            if (c.responseCode !in 200..299) null else oku(c)
        } catch (e: Exception) {
            null
        } finally {
            c.disconnect()
        }
    }

    private fun json(adres: String) =
        getir(adres) { c -> JSONObject(c.inputStream.bufferedReader().use { it.readText() }) }

    /** Open-Meteo: anahtarsız. Şehir bulunamaz ya da ulaşılamazsa null. */
    fun hava(sehir: String, gunSonra: Int = 0): String? = try {
        val yer = json("https://geocoding-api.open-meteo.com/v1/search?count=1&language=tr&name=" +
            URLEncoder.encode(sehir, "UTF-8"))!!.getJSONArray("results").getJSONObject(0)
        val v = json("https://api.open-meteo.com/v1/forecast?latitude=${yer.getDouble("latitude")}" +
            "&longitude=${yer.getDouble("longitude")}&timezone=auto&current=temperature_2m" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max")!!
        val g = v.getJSONObject("daily")
        val durum = when (g.getJSONArray("weather_code").getInt(gunSonra)) {
            0 -> "açık"
            1, 2 -> "parçalı bulutlu"
            3 -> "kapalı"
            45, 48 -> "sisli"
            in 51..67, in 80..82 -> "yağmurlu"
            in 71..77, 85, 86 -> "karlı"
            else -> "gök gürültülü sağanak"
        }
        val simdi = if (gunSonra == 0)
            "şu an ${v.getJSONObject("current").getDouble("temperature_2m").roundToInt()} derece, " else ""
        "${yer.getString("name")} ${if (gunSonra == 0) "bugün" else "yarın"} $durum, $simdi" +
            "en yüksek ${g.getJSONArray("temperature_2m_max").getDouble(gunSonra).roundToInt()}, " +
            "en düşük ${g.getJSONArray("temperature_2m_min").getDouble(gunSonra).roundToInt()} derece, " +
            "yağış ihtimali yüzde ${g.getJSONArray("precipitation_probability_max").optInt(gunSonra)}."
    } catch (e: Exception) {
        null
    }

    /** Google Haberler akışından ilk üç başlık ve bağlantısı. */
    fun haberler(): List<Kaynak> = getir("https://news.google.com/rss?hl=tr&gl=TR&ceid=TR:tr") { c ->
        val okuyucu = Xml.newPullParser()
        c.inputStream.use { akis ->
            okuyucu.setInput(akis, null)
            val liste = mutableListOf<Kaynak>()
            var icinde = false
            var baslik = ""
            var baglanti = ""
            while (liste.size < 3) {
                val olay = okuyucu.next()
                if (olay == XmlPullParser.END_DOCUMENT) break
                if (olay == XmlPullParser.START_TAG) {
                    if (okuyucu.name == "item") icinde = true
                    else if (icinde && okuyucu.name == "title") baslik = okuyucu.nextText()
                    else if (icinde && okuyucu.name == "link") baglanti = okuyucu.nextText()
                } else if (olay == XmlPullParser.END_TAG && okuyucu.name == "item") {
                    liste.add(Kaynak(baslik, baglanti))
                    icinde = false
                }
            }
            liste
        }
    }.orEmpty()
}
