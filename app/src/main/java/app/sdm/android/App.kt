package app.sdm.android

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Prefs.init(this)
    }
}
