package app.sdm.android

import android.app.Activity
import android.app.Application
import android.os.Bundle

class App : Application() {
    private var started = 0

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Store.init(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { started++; Updater.foreground = true }
            override fun onActivityStopped(activity: Activity) {
                started--
                if (started <= 0) { started = 0; Updater.foreground = false }
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { }
            override fun onActivityResumed(activity: Activity) { }
            override fun onActivityPaused(activity: Activity) { }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) { }
            override fun onActivityDestroyed(activity: Activity) { }
        })
    }
}
