package com.byrios.balotaspa

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import com.byrios.balotaspa.core.AppStore
import com.byrios.balotaspa.print.PrinterManager
import com.byrios.balotaspa.ui.BalotasApp
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.update.AppUpdater

class MainActivity : ComponentActivity() {
    private lateinit var store: AppStore
    private lateinit var printer: PrinterManager
    private lateinit var updater: AppUpdater

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(0xFF170D2C.toInt()),
        )
        super.onCreate(savedInstanceState)
        store = AppStore(applicationContext)
        printer = PrinterManager(applicationContext)
        updater = AppUpdater(applicationContext)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Brand.primary, background = Brand.appBottom, surface = Brand.darkBg)) {
                BalotasApp(store, printer, updater)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        store.onAppResumed()
        updater.onAppResumed()
    }

    override fun onDestroy() {
        store.close()
        printer.close()
        updater.close()
        super.onDestroy()
    }
}