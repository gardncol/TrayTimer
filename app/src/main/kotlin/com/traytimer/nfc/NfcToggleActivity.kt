package com.traytimer.nfc

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Invisible handler for NFC tags scanned while the app is in the background.
 * Toggles trays out/in and finishes immediately.
 */
class NfcToggleActivity : ComponentActivity() {

    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleTag(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleTag(intent)
    }

    private fun handleTag(intent: Intent?) {
        if (handled || !NfcSupport.isTagIntent(intent)) {
            finish()
            return
        }
        handled = true
        lifecycleScope.launch {
            val outNow = runCatching { NfcSupport.toggle(this@NfcToggleActivity, "nfc_tag") }.getOrNull()
            if (outNow != null) NfcSupport.showToast(this@NfcToggleActivity, outNow)
            finish()
        }
    }
}
