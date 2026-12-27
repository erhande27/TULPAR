package com.tulpar.asistan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Yavaşça göz kırpan yıldızlar ve soluk bulutsular. */
class Gokyuzu(context: Context) : View(context) {
    private val boya = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = Random(7)
    private val yildizlar = List(140) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat() * 6.28f) }
    private var zemin: Shader? = null
    private var mor: Shader? = null
    private var mavi: Shader? = null

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        zemin = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(Color.parseColor("#05030F"), Color.parseColor("#130A2B"), Color.parseColor("#050814")),
            null, Shader.TileMode.CLAMP)
        mor = RadialGradient(w * 0.85f, h * 0.18f, w * 0.8f, 0x557B2FF7, 0, Shader.TileMode.CLAMP)
        mavi = RadialGradient(w * 0.05f, h * 0.75f, w * 0.9f, 0x3322D3EE, 0, Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        boya.alpha = 255
        for (s in listOf(zemin, mor, mavi)) {
            boya.shader = s
            c.drawPaint(boya)
        }
        boya.shader = null
        boya.color = Color.WHITE
        val t = SystemClock.uptimeMillis() / 1000f
        val d = resources.displayMetrics.density
        for (y in yildizlar) {
            boya.alpha = (60 + 180 * (0.5f + 0.5f * sin(t * (0.4f + y[2]) + y[3]))).toInt()
            c.drawCircle(y[0] * width, y[1] * height, (0.4f + y[2] * 1.3f) * d, boya)
        }
        postInvalidateDelayed(60)
    }
}

/** Ortadaki küre: kapalıyken sönük, dinlerken parlar ve halkaları hızlanır. */
class Kure(context: Context) : View(context) {
    var acik = false
    private val boya = Paint(Paint.ANTI_ALIAS_FLAG)
    private val alan = RectF()

    override fun onDraw(c: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val yari = min(x, y)
        val d = resources.displayMetrics.density
        val t = SystemClock.uptimeMillis() / 1000f
        val nefes = 0.5f + 0.5f * sin(t * if (acik) 2.2f else 0.9f)

        boya.style = Paint.Style.FILL
        boya.alpha = 255
        boya.shader = RadialGradient(x, y, yari * (0.82f + 0.18f * nefes),
            intArrayOf(if (acik) 0xCC9D6BFF.toInt() else 0x55543A8C, 0x223B82F6, 0),
            floatArrayOf(0.35f, 0.7f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, yari, boya)
        boya.shader = RadialGradient(x - yari * 0.15f, y - yari * 0.2f, yari * 0.75f,
            intArrayOf(if (acik) 0xFF8B5CF6.toInt() else 0xFF2A1E4A.toInt(), 0xFF0B0620.toInt()),
            null, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, yari * 0.52f, boya)
        boya.shader = null

        boya.style = Paint.Style.STROKE
        val hiz = if (acik) 45f else 10f
        val renkler = intArrayOf(0xFF67E8F9.toInt(), 0xFFC4B5FD.toInt(), 0xFFF0ABFC.toInt())
        for (i in 0..2) {
            val r = yari * (0.62f + i * 0.13f)
            alan.set(x - r, y - r, x + r, y + r)
            boya.color = renkler[i]
            boya.strokeWidth = (2.2f - i * 0.5f) * d
            boya.alpha = if (acik) 230 else 100
            val bas = (t * hiz * (i + 1) * if (i == 1) -1 else 1) % 360f
            c.drawArc(alan, bas, 110f, false, boya)
            c.drawArc(alan, bas + 180f, 60f, false, boya)
            boya.style = Paint.Style.FILL
            val aci = (bas + 110f) * PI.toFloat() / 180f
            c.drawCircle(x + r * cos(aci), y + r * sin(aci), 2.5f * d, boya)
            boya.style = Paint.Style.STROKE
        }

        boya.style = Paint.Style.FILL
        boya.color = Color.WHITE
        boya.textAlign = Paint.Align.CENTER
        boya.typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
        boya.textSize = yari * 0.17f
        boya.letterSpacing = 0.3f
        c.drawText("TULPAR", x, y + boya.textSize * 0.35f, boya)
        postInvalidateOnAnimation()
    }
}
