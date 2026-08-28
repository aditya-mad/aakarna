package com.aakarna.app

import android.app.Application
import com.aakarna.app.data.db.AakarnaDatabase

class AakarnaApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // Pre-warm Room Database
        AakarnaDatabase.getDatabase(this)
    }
}
