package com.spacedev.reminder

import android.app.Application
import com.spacedev.reminder.data.repositories.Repository

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // Make sure this month and next exist before anything reads them.
        Repository.get(this).ensureOccurrences()
    }
}
