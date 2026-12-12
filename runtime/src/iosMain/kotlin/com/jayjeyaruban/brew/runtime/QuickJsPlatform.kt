package com.jayjeyaruban.brew.runtime

import app.cash.zipline.EngineApi
import app.cash.zipline.QuickJs
import kotlin.OptIn

actual object QuickJsPlatform {
    @OptIn(EngineApi::class)
    actual fun engine(): QuickJsEngine = DefaultQuickJsEngine(QuickJs.create())
}
