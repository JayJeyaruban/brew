package com.jayjeyaruban.brew.androidApp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.jayjeyaruban.brew.App
import com.jayjeyaruban.brew.data.database.AndroidDriverFactory
import com.jayjeyaruban.brew.di.AppGraph

class AppActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            App(AppGraph(AndroidDriverFactory(this)))
        }
    }
}
