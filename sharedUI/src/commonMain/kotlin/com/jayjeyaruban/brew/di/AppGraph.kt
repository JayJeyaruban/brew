package com.jayjeyaruban.brew.di

import com.jayjeyaruban.brew.data.database.DatabaseDriverFactory
import com.jayjeyaruban.brew.runtime.SqliteSnapshotStore
import com.jayjeyaruban.brew.runtime.db.RuntimeDatabase

class AppGraph(driverFactory: DatabaseDriverFactory) {
    val runtimeStore by lazy {
        SqliteSnapshotStore(driverFactory.createDriver(RuntimeDatabase.Schema, "brew-runtime.db"))
    }
}
