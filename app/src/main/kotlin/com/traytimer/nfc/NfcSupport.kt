package com.traytimer.nfc

import android.content.Context
import android.content.Intent
import android.nfc.NfcAdapter
import android.widget.Toast
import com.traytimer.core.Graph
import com.traytimer.core.TimerActions
import com.traytimer.core.logic.Analytics

/** Shared NFC tag handling used by both foreground dispatch and the tag activity. */
object NfcSupport {

    fun isTagIntent(intent: Intent?): Boolean {
        return when (intent?.action) {
            NfcAdapter.ACTION_TAG_DISCOVERED,
            NfcAdapter.ACTION_TECH_DISCOVERED,
            NfcAdapter.ACTION_NDEF_DISCOVERED -> true
            else -> false
        }
    }

    /**
     * Toggles the timer from an NFC tag. Returns true when trays are now OUT,
     * false when they are back IN, or null when NFC toggling is disabled.
     */
    suspend fun toggle(context: Context, source: String): Boolean? {
        val settings = Graph.settingsStore.current()
        if (!settings.nfcToggleEnabled) return null
        val outNow = TimerActions.toggle(context, source, fromBackground = true)
        Analytics.log("nfc_toggle", mapOf("out" to outNow, "source" to source))
        return outNow
    }

    fun showToast(context: Context, outNow: Boolean) {
        val message = if (outNow) {
            "Trays out — timer started"
        } else {
            "Trays in — timer paused"
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
