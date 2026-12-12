package com.jayjeyaruban.brew

import androidx.compose.runtime.Composable
import androidx.compose.runtime.retain.retain
import com.jayjeyaruban.brew.di.AppGraph
import com.jayjeyaruban.brew.ui.runtime.LocalAuthoringAdapter
import com.jayjeyaruban.brew.ui.runtime.RuntimeHost
import com.jayjeyaruban.brew.ui.theme.Theme

@Composable
fun App(appGraph: AppGraph, authoring: LocalAuthoringAdapter? = null) = Theme {
    val appGraph = retain { appGraph }
    RuntimeHost(appGraph, authoring = authoring)
}
