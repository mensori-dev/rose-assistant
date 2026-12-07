package com.rose.assistant

import android.app.Application

class RoseApplication : Application() {

    /**
     * Один RoseViewModel на процесс, а не на экран: островок и уведомления
     * должны уметь отдавать команды, даже когда приложение свёрнуто.
     */
    val rose: RoseViewModel by lazy { RoseViewModel(this) }

    override fun onCreate() {
        super.onCreate()
        CrashLog.init(this)
    }
}
