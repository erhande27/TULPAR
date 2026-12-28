package com.tulpar.asistan

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.sqrt

/** Telefon masada düz dururken masaya üç kez vurulduğunu ivmeölçerden anlar. */
class Vurus(context: Context, private val uc: () -> Unit) : SensorEventListener {
    private val yonetici = context.getSystemService(SensorManager::class.java)
    private var acik = false
    private val orta = FloatArray(3)
    private var ornek = 0
    private var sayi = 0
    private var sonVurus = 0L
    private var sessizlik = 0L

    fun ayarla(ac: Boolean) {
        if (ac == acik) return
        val algilayici = yonetici.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        acik = ac
        ornek = 0
        sayi = 0
        if (ac) yonetici.registerListener(this, algilayici, 10000) else yonetici.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val v = e.values
        if (ornek == 0) v.copyInto(orta, 0, 0, 3)
        val dx = v[0] - orta[0]
        val dy = v[1] - orta[1]
        val dz = v[2] - orta[2]
        for (i in 0..2) orta[i] += (v[i] - orta[i]) * 0.08f
        if (++ornek < 50) return
        val an = SystemClock.elapsedRealtime()
        val guc = sqrt(dx * dx + dy * dy + dz * dz)
        // Elde ya da cepteyken (düz değil ya da sert hareket) sayma.
        if (abs(orta[2]) < 9f || guc > 7f) {
            sayi = 0
            return
        }
        if (an < sessizlik || guc < 0.45f || an - sonVurus < 160) return
        sayi = if (an - sonVurus <= 700) sayi + 1 else 1
        sonVurus = an
        if (sayi >= 3) {
            sayi = 0
            sessizlik = an + 3000
            uc()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
