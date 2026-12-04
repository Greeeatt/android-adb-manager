package com.greeeatt.adbmanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.greeeatt.adbmanager.ui.MainScreen
import com.greeeatt.adbmanager.ui.MainViewModel
import com.greeeatt.adbmanager.ui.theme.AdbManagerTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AdbManagerTheme {
                MainScreen(viewModel = viewModel)
            }
        }
    }
}
