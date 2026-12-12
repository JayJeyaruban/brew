package com.jayjeyaruban.brew.runtime

import app.cash.sqldelight.db.SqlDriver
import com.jayjeyaruban.brew.runtime.db.RuntimeDatabase
import kotlinx.serialization.json.Json

/** One SQLite statement atomically replaces definitions and drafts together. */
class SqliteSnapshotStore(driver: SqlDriver) : SnapshotStore {
    private val queries = RuntimeDatabase(driver).snapshotQueries

    override fun load(): RuntimeSnapshot? = queries.read().executeAsOneOrNull()?.let {
        require(it.length <= MAX_SNAPSHOT) { "Saved application exceeds size limit" }
        Json.decodeFromString<RuntimeSnapshot>(it)
    }

    override fun save(snapshot: RuntimeSnapshot) {
        val document = Json.encodeToString(snapshot)
        require(document.length <= MAX_SNAPSHOT) { "Application exceeds storage limit" }
        queries.save(document)
    }

    companion object {
        private const val MAX_SNAPSHOT = 2_097_152
    }
}
