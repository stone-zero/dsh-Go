package io.github.ccch1mneyyy.dsh_app.meow

import android.app.Activity
import android.os.Bundle

/** Launched explicitly by the MAA Meow helper to toggle the native game preview window. */
class MeowPreviewActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MeowPreviewOverlay.toggle(this)
        finish()
    }
}
