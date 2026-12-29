package com.receipttracker.app

import android.content.Context
import com.receipttracker.app.data.ReceiptBackup
import com.receipttracker.app.data.ReceiptRepository
import com.receipttracker.app.data.local.ReceiptDatabase
import com.receipttracker.app.data.local.ReceiptImageStorage
import com.receipttracker.app.data.local.SettingsStore
import com.receipttracker.app.data.ondevice.LocalLlmReceiptExtractor
import com.receipttracker.app.data.ondevice.LocalModelManager
import com.receipttracker.app.data.ondevice.MlKitReceiptOcr
import com.receipttracker.app.data.remote.GeminiReceiptExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** For work that must outlive the screen that started it, such as multi-GB model downloads. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: ReceiptDatabase by lazy {
        ReceiptDatabase.getInstance(appContext)
    }

    val settingsStore: SettingsStore by lazy {
        SettingsStore(appContext)
    }

    val imageStorage: ReceiptImageStorage by lazy {
        ReceiptImageStorage(appContext)
    }

    val localModelManager: LocalModelManager by lazy {
        LocalModelManager(appContext)
    }

    val mlKitReceiptOcr: MlKitReceiptOcr by lazy {
        MlKitReceiptOcr(appContext)
    }

    val localLlmExtractor: LocalLlmReceiptExtractor by lazy {
        LocalLlmReceiptExtractor(
            ocr = mlKitReceiptOcr,
            modelManager = localModelManager
        )
    }

    val geminiExtractor: GeminiReceiptExtractor by lazy {
        GeminiReceiptExtractor()
    }

    val receiptBackup: ReceiptBackup by lazy {
        ReceiptBackup(appContext, database, imageStorage, settingsStore)
    }

    val receiptRepository: ReceiptRepository by lazy {
        ReceiptRepository(
            dao = database.receiptDao(),
            labelDao = database.productLabelDao(),
            imageStorage = imageStorage,
            extractor = geminiExtractor,
            localExtractor = localLlmExtractor,
            localModelManager = localModelManager,
            settingsStore = settingsStore,
            applicationScope = applicationScope
        )
    }
}
