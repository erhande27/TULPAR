package com.tulpar.asistan

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build

/**
 * Sürüş ve mola sayacı (AB 561/2006: 4,5 saat sürüşte 45 dakika mola; 15 + 30 bölünebilir).
 * Yardımcıdır; yasal kayıt takograftır.
 */
object Mola {
    private const val DK = 60_000L
    private const val SINIR = 270 * DK

    private fun ayar(c: Context) = c.getSharedPreferences("tulpar", Context.MODE_PRIVATE)

    private fun sure(ms: Long): String {
        val dk = (ms / DK).toInt()
        return if (dk >= 60) "${dk / 60} saat ${dk % 60} dakika" else "$dk dakika"
    }

    /** Süren molayı, şu ana kadarki uzunluğuna göre sayar: (birikmiş sürüş, ilk parça alındı mı). */
    private fun molaSonrasi(c: Context, simdi: Long): Pair<Long, Boolean> {
        val a = ayar(c)
        var birikmis = a.getLong("surusBirikmis", 0)
        var yarim = a.getBoolean("molaYarim", false)
        val mola = a.getLong("molaBas", 0)
        if (mola > 0) {
            val d = simdi - mola
            if (d >= 45 * DK || (yarim && d >= 30 * DK)) {
                birikmis = 0
                yarim = false
            } else if (d >= 15 * DK) yarim = true
        }
        return birikmis to yarim
    }

    fun basla(c: Context): String {
        val a = ayar(c)
        val simdi = System.currentTimeMillis()
        if (a.getLong("surusBas", 0) > 0) return durum(c)
        val (birikmis, yarim) = molaSonrasi(c, simdi)
        a.edit().putLong("surusBas", simdi).putLong("surusBirikmis", birikmis)
            .putBoolean("molaYarim", yarim).putLong("molaBas", 0).apply()
        iptal(c)
        val kalan = SINIR - birikmis
        if (kalan <= 0) return "Sürüş süren dolmuş. Yola çıkma, önce mola ver."
        if (kalan > 15 * DK) {
            kur(c, 1, simdi + kalan - 15 * DK, "On beş dakika sonra mola vermen gerekiyor. Park yeri bak.")
        }
        kur(c, 2, simdi + kalan, "Sürüş süren doldu. Güvenli bir yerde dur ve mola ver.")
        return "Sayaç başladı. ${sure(kalan)} sonra mola. Yolun açık olsun."
    }

    fun mola(c: Context): String {
        val a = ayar(c)
        val bas = a.getLong("surusBas", 0)
        if (bas == 0L) return "Sürüş sayacı zaten kapalı."
        val simdi = System.currentTimeMillis()
        val birikmis = a.getLong("surusBirikmis", 0) + simdi - bas
        val gereken = if (a.getBoolean("molaYarim", false)) 30 else 45
        a.edit().putLong("surusBas", 0).putLong("surusBirikmis", birikmis).putLong("molaBas", simdi).apply()
        iptal(c)
        kur(c, 3, simdi + gereken * DK, "Molan doldu. Yola çıkarken sürüşe başladım de.")
        return "Mola başladı, $gereken dakika. Bitince haber veririm. Biraz yürü, belini aç."
    }

    fun durum(c: Context): String {
        val a = ayar(c)
        val simdi = System.currentTimeMillis()
        val bas = a.getLong("surusBas", 0)
        if (bas > 0) {
            val surulen = a.getLong("surusBirikmis", 0) + simdi - bas
            return if (surulen >= SINIR) "Sürüş süren doldu, hemen güvenli bir yerde mola ver."
            else "${sure(surulen)} sürdün. Molaya ${sure(SINIR - surulen)} var."
        }
        val mola = a.getLong("molaBas", 0)
        if (mola == 0L) return "Sayaç kapalı. Yola çıkarken sürüşe başladım de."
        val (birikmis, _) = molaSonrasi(c, simdi)
        return "${sure(simdi - mola)} mola verdin. " +
            if (birikmis == 0L) "Molan tamam."
            else "Şimdi çıkarsan ${sure(maxOf(0L, SINIR - birikmis))} sürüş hakkın var."
    }

    fun bitir(c: Context): String {
        ayar(c).edit().remove("surusBas").remove("surusBirikmis").remove("molaBas").remove("molaYarim").apply()
        iptal(c)
        return "Sayacı sıfırladım. İyi dinlenmeler."
    }

    private fun niyet(c: Context, no: Int, yazi: String) = PendingIntent.getBroadcast(
        c, 100 + no, Intent(c, MolaAlici::class.java).putExtra("yazi", yazi),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun kur(c: Context, no: Int, zaman: Long, yazi: String) {
        val am = c.getSystemService(AlarmManager::class.java)
        val is_ = niyet(c, no, yazi)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, zaman, is_)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, zaman, is_)
        }
    }

    private fun iptal(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        for (no in 1..3) am.cancel(niyet(c, no, ""))
    }
}

/** Zamanı gelen mola uyarısını sesli bildirim olarak gösterir. */
class MolaAlici : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val yazi = i.getStringExtra("yazi") ?: return
        val yonetici = c.getSystemService(NotificationManager::class.java)
        val kanal = NotificationChannel("mola", "Mola uyarıları", NotificationManager.IMPORTANCE_HIGH)
        kanal.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        kanal.enableVibration(true)
        yonetici.createNotificationChannel(kanal)
        yonetici.notify(7, Notification.Builder(c, "mola")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Yaver: mola")
            .setStyle(Notification.BigTextStyle().bigText(yazi))
            .setContentText(yazi)
            .setAutoCancel(true)
            .build())
    }
}
