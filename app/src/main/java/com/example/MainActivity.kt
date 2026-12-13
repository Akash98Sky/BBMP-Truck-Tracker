package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableIntStateOf
import com.example.service.NotificationHelper
import com.example.ui.NammaBbmpApp
import com.example.ui.theme.NammaBbmpTheme
import com.example.ui.viewmodel.TruckTrackerViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: TruckTrackerViewModel by viewModels()
    private val autoStartTriggerCount = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationHelper.cancelWindowStartAlarm(this)
        if (intent?.getBooleanExtra("auto_start_listening", false) == true) {
            autoStartTriggerCount.intValue += 1
        }
        setContent {
            NammaBbmpTheme {
                NammaBbmpApp(
                    viewModel = viewModel,
                    autoStartRequestVersion = autoStartTriggerCount.intValue
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        NotificationHelper.cancelWindowStartAlarm(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        NotificationHelper.cancelWindowStartAlarm(this)
        if (intent.getBooleanExtra("auto_start_listening", false)) {
            autoStartTriggerCount.intValue += 1
        }
    }
}
