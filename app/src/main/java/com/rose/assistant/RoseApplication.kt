package com.rose.assistant

import android.app.Application

class RoseApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        CrashLog.init(this)
    }
}
