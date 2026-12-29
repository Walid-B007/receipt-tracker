package com.receipttracker.app

import android.app.Application

class ReceiptTrackerApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.receiptRepository.cleanUpOrphanedImages()
    }
}
