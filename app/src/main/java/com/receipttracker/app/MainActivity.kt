package com.receipttracker.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.receipttracker.app.ui.navigation.ReceiptTrackerNavApp
import com.receipttracker.app.ui.theme.ReceiptTrackerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Other apps can start this screen, and Navigation follows deep links found in the intent:
        // that would let them open a receipt form on any file of their choice.
        intent = Intent(this, MainActivity::class.java)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ReceiptTrackerApp).container
        setContent {
            ReceiptTrackerTheme {
                ReceiptTrackerNavApp(container = container)
            }
        }
    }
}
