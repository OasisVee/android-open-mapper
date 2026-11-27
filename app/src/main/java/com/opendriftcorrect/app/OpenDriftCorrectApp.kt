package com.opendriftcorrect.app

import android.app.Application
import com.opendriftcorrect.app.util.AppLog
import java.io.File

class OpenDriftCorrectApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.setCrashLogFile(File(cacheDir, AppLog.CRASH_LOG_NAME))
        AppLog.installCrashHandler()
        AppLog.i("App", "OpenDriftCorrect ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) started")
    }
}
