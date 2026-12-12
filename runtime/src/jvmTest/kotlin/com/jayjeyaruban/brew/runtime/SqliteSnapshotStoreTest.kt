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

    @Test
    fun collectionRecordsAndAllocatedIdsSurviveSqliteRestart() = runTest {
        val file = Files.createTempFile("brew-records-", ".sqlite").toFile()
        val base = calculatorDefinition()
        val widget =
            base.widgets.getValue("calculator").copy(
                actions =
                    base.widgets.getValue("calculator").actions +
                        ("save" to "function(input) { return {patch: {}, inserts: {brews: [{dose: Number(input.state.dose)}]}}; }"),
                capabilities = mapOf("save" to ActionCapabilities(inserts = setOf("brews"))),
            )
        val definition =
            base.copy(
                widgets = mapOf("calculator" to widget),
                collections =
                    mapOf("brews" to CollectionDefinition(mapOf("dose" to FieldType.NUMBER))),
            )
        try {
            JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}").use { driver ->
                RuntimeDatabase.Schema.create(driver)
                val runtime = ApplicationRuntime.open(SqliteSnapshotStore(driver), definition)
                runtime.dispatch("first", "save")
                assertEquals(
                    "record-1",
                    (
                        runtime.state.value.collections
                            .getValue("brews")
                            .single()
                            .getValue("id") as JsonPrimitive
                    ).content,
                )
            }
            JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}").use { driver ->
                val runtime = ApplicationRuntime.open(SqliteSnapshotStore(driver), calculatorDefinition())
                assertEquals(
                    "record-1",
                    (
                        runtime.state.value.collections
                            .getValue("brews")
                            .single()
                            .getValue("id") as JsonPrimitive
                    ).content,
                )
                runtime.dispatch("second", "save")
                assertEquals(
                    "record-2",
                    (
                        runtime.state.value.collections
                            .getValue("brews")
                            .last()
                            .getValue("id") as JsonPrimitive
                    ).content,
                )
            }
        } finally {
            file.delete()
        }
    }
}
