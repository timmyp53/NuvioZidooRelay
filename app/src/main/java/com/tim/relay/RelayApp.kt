package com.tim.relay
import android.app.Application
class RelayApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val appContext = this
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { CrashLog.capture(appContext, "uncaught(" + t.name + ")", e) }
            android.os.Process.killProcess(android.os.Process.myPid())
            Runtime.getRuntime().exit(1)
        }
    }
}