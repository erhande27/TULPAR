package com.tulpar.asistan

import android.app.Notification
import android.service.notification.NotificationListenerService

/** Yalnızca sorulduğunda ekrandaki bildirimleri okur; hiçbir şey saklamaz ya da internete göndermez. */
class BildirimDinleyici : NotificationListenerService() {

    companion object {
        @Volatile private var bagli: BildirimDinleyici? = null

        private val mesajlasma = listOf("whatsapp", "mms", "messaging", "telegram", "signal")
        private val posta = listOf("android.gm", "mail", "outlook")

        /** tur: "mail", "whatsapp" ya da null (hepsi). İzin yoksa null döner. */
        fun oku(tur: String?): List<String>? {
            val servis = bagli ?: return null
            return servis.activeNotifications.orEmpty()
                .filter { b ->
                    val p = b.packageName
                    val n = b.notification
                    val ilgili = when (tur) {
                        "mail" -> posta.any { p.contains(it) }
                        "whatsapp" -> p.contains("whatsapp")
                        else -> (mesajlasma + posta).any { p.contains(it) } ||
                            n.category == Notification.CATEGORY_MESSAGE || n.category == Notification.CATEGORY_EMAIL
                    }
                    ilgili && !b.isOngoing && n.flags and Notification.FLAG_GROUP_SUMMARY == 0
                }
                .sortedByDescending { it.postTime }
                .mapNotNull { b ->
                    val e = b.notification.extras
                    val kimden = e.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return@mapNotNull null
                    val metin = (e.getCharSequence(Notification.EXTRA_TEXT) ?: "").toString()
                    "$kimden: ${metin.take(200)}"
                }
                .distinct()
        }
    }

    override fun onListenerConnected() {
        bagli = this
    }

    override fun onListenerDisconnected() {
        bagli = null
    }
}
