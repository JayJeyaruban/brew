package com.jayjeyaruban.brew.runtime

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.jayjeyaruban.brew.runtime.db.RuntimeDatabase
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class SqliteSnapshotStoreTest {
    @Test
    fun definitionsAndDraftsSurviveClosingAndReopeningSqlite() = runTest {
        val file = Files.createTempFile("brew-runtime-", ".sqlite").toFile()
        try {
            JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}").use { driver ->
                RuntimeDatabase.Schema.create(driver)
                val runtime = ApplicationRuntime.open(SqliteSnapshotStore(driver), calculatorDefinition())
                runtime.write("first", "dose", JsonPrimitive("21"))
                runtime.activate(runtime.stage(calculatorDefinition(precision = 3)))
            }
            JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}").use { driver ->
                val restored = ApplicationRuntime.open(SqliteSnapshotStore(driver), calculatorDefinition())
                assertEquals(2L, restored.state.value.definition.revision)
                assertEquals(
                    JsonPrimitive("21"),
                    restored.state.value.instances
                        .getValue("first")
                        .state["dose"],
                )
                assertEquals(
                    JsonPrimitive("1:1.714"),
                    restored.state.value.instances
                        .getValue("first")
                        .derived
                        .getValue("ratio")["label"],
                )
            }
        } finally {
            file.delete()
        }
    }
}
