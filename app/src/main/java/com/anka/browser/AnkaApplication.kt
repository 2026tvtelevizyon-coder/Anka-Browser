package com.anka.browser

import android.app.Application
import com.anka.browser.data.AnkaStore
import com.anka.browser.frida.FridaManager

class AnkaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AnkaStore.init(this)
        FridaManager.init(this)
    }
}
