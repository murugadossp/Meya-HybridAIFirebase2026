package com.meya.truecost

import android.app.Application
import com.meya.truecost.data.CloudConfig
import com.meya.truecost.data.ReminderScheduler
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class MeyaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
        CloudConfig.start(this)
        ReminderScheduler.ensureChannel(this)
    }
}
