package com.tulpar.asistan

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Ekran onayı. Telefon kilitliyse önce kilidin açılması istenir. */
class OnayActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        val kutu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        kutu.addView(TextView(this).apply {
            text = TulparServisi.onayMetni
            textSize = 20f
        })
        kutu.addView(Button(this).apply {
            text = "Onayla"
            setOnClickListener {
                val kilit = getSystemService(KeyguardManager::class.java)
                if (!kilit.isKeyguardLocked) bitir("ONAY")
                else kilit.requestDismissKeyguard(this@OnayActivity, object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() = bitir("ONAY")
                })
            }
        })
        kutu.addView(Button(this).apply {
            text = "İptal"
            setOnClickListener { bitir("IPTAL") }
        })
        setContentView(kutu)
    }

    private fun bitir(karar: String) {
        startService(Intent(this, TulparServisi::class.java).setAction(karar))
        finish()
    }
}
