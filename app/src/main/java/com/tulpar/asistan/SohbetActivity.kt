package com.tulpar.asistan

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/** Yazışma geçmişi. Yalnızca bellekte durur; uygulama kapanınca silinir. */
object Sohbet {
    class Mesaj(val soru: String, var yanit: Yanit? = null)

    val mesajlar = ArrayList<Mesaj>()
    var degisti: (() -> Unit)? = null

    fun gecmis(): List<Pair<String, String>> = synchronized(mesajlar) {
        mesajlar.filter { it.yanit != null }.takeLast(6).map { it.soru to it.yanit!!.metin.take(2000) }
    }

    fun ekle(soru: String, yanit: Yanit? = null): Mesaj = Mesaj(soru, yanit).also {
        synchronized(mesajlar) {
            mesajlar.add(it)
            while (mesajlar.size > 50) mesajlar.removeAt(0)
        }
        haberVer()
    }

    fun haberVer() {
        Handler(Looper.getMainLooper()).post { degisti?.invoke() }
    }
}

/** Yazarak konuşma ekranı: uzun cevap, fikir ve kod. */
class SohbetActivity : Activity() {
    private val arka = Color.parseColor("#05030F")
    private val yazi = Color.parseColor("#EDE9FE")
    private val soluk = Color.parseColor("#9C93C4")
    private val altin = Color.parseColor("#C4B5FD")
    private lateinit var liste: LinearLayout
    private lateinit var kaydir: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = arka
        window.navigationBarColor = arka

        liste = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        kaydir = ScrollView(this).apply { addView(liste) }

        val ust = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        ust.addView(dugme("←") { finish() })
        ust.addView(metin("Yaver ile yazış", 18f, yazi).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, -2, 1f))
        ust.addView(dugme("Temizle") {
            synchronized(Sohbet.mesajlar) { Sohbet.mesajlar.clear() }
            ciz()
        })

        val ortak = Switch(this).apply {
            text = "Ortak akıl: hepsi birlikte düşünsün (yavaş)"
            setTextColor(soluk)
            textSize = 13f
            setPadding(dp(14), 0, dp(14), 0)
        }
        val kutu = EditText(this).apply {
            hint = "Sor ya da iste..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 5
            setTextColor(yazi)
            setHintTextColor(soluk)
        }
        val alt = LinearLayout(this).apply {
            gravity = Gravity.BOTTOM
            setPadding(dp(8), 0, dp(8), dp(8))
        }
        alt.addView(kutu, LinearLayout.LayoutParams(0, -2, 1f))
        alt.addView(dugme("Gönder") {
            val soru = kutu.text.toString().trim()
            if (soru.isNotEmpty()) {
                kutu.setText("")
                gonder(soru, ortak.isChecked || Beyin.zorMu(soru))
            }
        })

        val kok = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(arka)
            fitsSystemWindows = true
        }
        kok.addView(ust)
        kok.addView(kaydir, LinearLayout.LayoutParams(-1, 0, 1f))
        kok.addView(ortak)
        kok.addView(alt)
        if (Build.VERSION.SDK_INT >= 30) {
            // Yeni Android'de klavye ve sistem çubukları için boşluk elle verilir.
            window.setDecorFitsSystemWindows(false)
            kok.setOnApplyWindowInsetsListener { v, ic ->
                val b = ic.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(kok)
    }

    private fun gonder(soru: String, derin: Boolean) {
        val gecmis = Sohbet.gecmis()
        val mesaj = Sohbet.ekle(soru)
        val beyin = Beyin(getSharedPreferences("tulpar", MODE_PRIVATE))
        thread {
            mesaj.yanit = beyin.konus(gecmis, soru, derin)
                ?: Yanit("Şu an hiçbir yapay zekâya ulaşamadım. İnterneti ve anahtarları kontrol et.", "")
            Sohbet.haberVer()
        }
    }

    private fun ciz() {
        liste.removeAllViews()
        val kopya = synchronized(Sohbet.mesajlar) { ArrayList(Sohbet.mesajlar) }
        if (kopya.isEmpty()) liste.addView(metin(
            "Soru sor, fikir iste ya da \"şunun kodunu yaz\" de.", 14f, soluk))
        for (m in kopya) {
            liste.addView(balon(m.soru, "#3B2A7A"), yer(Gravity.END))
            val y = m.yanit
            if (y == null) {
                liste.addView(metin("Düşünüyorum...", 14f, soluk), yer(Gravity.START))
                continue
            }
            y.metin.split("```").forEachIndexed { i, parca ->
                if (i % 2 == 1) kod(parca) else if (parca.isNotBlank()) liste.addView(
                    balon(parca.replace("**", "").replace(Regex("(?m)^#+ "), "").trim(), "#1A1238"),
                    yer(Gravity.START))
            }
            if (y.dayanak.isNotBlank()) liste.addView(metin(y.dayanak, 11f, soluk), yer(Gravity.START))
            y.kaynaklar.forEach { k ->
                liste.addView(metin("🔗 ${k.baslik.take(70)}", 12f, altin).apply {
                    setOnClickListener {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(k.adres)))
                        } catch (e: Exception) {
                            Toast.makeText(context, "Bağlantı açılamadı.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }, yer(Gravity.START))
            }
        }
        kaydir.post { kaydir.fullScroll(View.FOCUS_DOWN) }
    }

    private fun kod(parca: String) {
        // İlk satır dil adıdır (python, kotlin...).
        val govde = if (parca.substringBefore('\n').trim().length < 15) parca.substringAfter('\n') else parca
        val metin = govde.trimEnd()
        liste.addView(HorizontalScrollView(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = dp(10).toFloat()
            }
            addView(TextView(context).apply {
                text = metin
                typeface = Typeface.MONOSPACE
                textSize = 12f
                setTextColor(yazi)
                setTextIsSelectable(true)
                setPadding(dp(10), dp(10), dp(10), dp(10))
            })
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        liste.addView(dugme("Kodu kopyala") {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("kod", metin))
            Toast.makeText(this, "Kopyalandı.", Toast.LENGTH_SHORT).show()
        }, yer(Gravity.START))
    }

    private fun yer(yon: Int) = LinearLayout.LayoutParams(-2, -2).apply {
        gravity = yon
        topMargin = dp(8)
    }

    private fun balon(t: String, renk: String) = metin(t, 15f, yazi).apply {
        setTextIsSelectable(true)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = GradientDrawable().apply {
            setColor(Color.parseColor(renk))
            cornerRadius = dp(16).toFloat()
        }
    }

    private fun metin(t: String, boyut: Float, renk: Int) = TextView(this).apply {
        text = t
        textSize = boyut
        setTextColor(renk)
    }

    private fun dugme(ad: String, tikla: () -> Unit) = Button(this).apply {
        text = ad
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        setTextColor(yazi)
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#66221548"))
            cornerRadius = dp(20).toFloat()
        }
        setPadding(dp(14), 0, dp(14), 0)
        setOnClickListener { tikla() }
    }

    private fun dp(d: Int) = (d * resources.displayMetrics.density).toInt()

    override fun onResume() {
        super.onResume()
        Sohbet.degisti = { ciz() }
        ciz()
    }

    override fun onPause() {
        Sohbet.degisti = null
        super.onPause()
    }
}
