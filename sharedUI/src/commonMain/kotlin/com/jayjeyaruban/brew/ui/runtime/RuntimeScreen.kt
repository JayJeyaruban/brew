package com.jayjeyaruban.brew.ui.runtime

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jayjeyaruban.brew.di.AppGraph
import com.jayjeyaruban.brew.runtime.ApplicationRuntime
import com.jayjeyaruban.brew.runtime.calculatorDefinition
import com.jayjeyaruban.brew.runtime.savedRecordsDefinition
import dev.ynagai.a2ui.compose.A2uiSurface
import dev.ynagai.a2ui.compose.ComponentRenderer
import dev.ynagai.a2ui.compose.LocalA2uiRegistry
import dev.ynagai.a2ui.compose.rememberString
import dev.ynagai.a2ui.core.protocol.ActionMessage
import dev.ynagai.a2ui.core.protocol.RendererToAgentMessage
import dev.ynagai.a2ui.material3.Material3Components
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.JsonPrimitive

@Composable
fun RuntimeHost(graph: AppGraph, modifier: Modifier = Modifier) {
    var runtime by remember { mutableStateOf<ApplicationRuntime?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(graph, attempt) {
        error = null
        try {
            runtime = ApplicationRuntime.open(graph.runtimeStore, calculatorDefinition(), presentationValidator = A2uiProjection::validate)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Unable to open saved application"
        }
    }
    val ready = runtime
    Box(modifier) {
        if (ready != null) {
            RuntimeScreen(ready)
        } else {
            Scaffold { safePadding ->
                Column(Modifier.fillMaxSize().padding(safePadding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Brew", style = MaterialTheme.typography.headlineLarge)
                    if (error == null) {
                        CircularProgressIndicator()
                        Text("Opening your application…")
                    } else {
                        Text("Unable to open the saved application", style = MaterialTheme.typography.titleLarge)
                        Text(error.orEmpty())
                        Text("Your saved definitions and drafts have not been replaced.")
                        Button(onClick = { attempt++ }) { Text("Retry") }
                    }
                }
            }
        }
    }
}

@Composable
private fun RuntimeScreen(runtime: ApplicationRuntime, modifier: Modifier = Modifier) {
    val view by runtime.state.collectAsState()
    val projection = remember(runtime) { A2uiProjection() }
    val commands = remember(runtime) { Channel<suspend () -> Unit>(64) }
    var message by remember { mutableStateOf("Edits are saved on this device.") }
    var failed by remember { mutableStateOf(false) }
    var failureVersion by remember { mutableIntStateOf(0) }
    LaunchedEffect(runtime) {
        try {
            for (command in commands) {
                try {
                    command()
                    failed = false
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    failed = true
                    failureVersion++
                    message = "Change rejected: ${failure.message ?: "unknown error"}"
                }
            }
        } finally {
            commands.close()
        }
    }
    val enqueue: (suspend () -> Unit) -> Unit = { command ->
        if (commands.trySend(command).isFailure) {
            failed = true
            failureVersion++
            message = "Too many pending edits. Please try again."
        }
    }
    val onMessage: (RendererToAgentMessage) -> Unit = { event ->
        if (event is ActionMessage) {
            enqueue {
                runtime.dispatch(event.surfaceId, event.name, event.context)
                projection.publish(runtime.state.value)
                message =
                    if (event.name == "save") "Record saved. This draft was reset to its defaults." else "Action completed. Draft saved."
            }
        }
    }
    val registry =
        remember(runtime, projection, failureVersion) {
            Material3Components.Basic.with(
                mapOf(
                    "TextField" to
                        runtimeTextField { instance, field, value, settled ->
                            enqueue {
                                runtime.write(instance, field, JsonPrimitive(value))
                                projection.publish(runtime.state.value)
                                settled()
                                message = "Draft saved on this device."
                            }
                        },
                    "Widget" to
                        ComponentRenderer { scope, childModifier ->
                            val instance = scope.rememberString("instanceId")
                            if (instance != null) {
                                A2uiSurface(
                                    projection.renderer,
                                    instance,
                                    LocalA2uiRegistry.current,
                                    childModifier.fillMaxWidth(),
                                    onMessage = onMessage,
                                )
                            }
                        },
                    "TextList" to
                        ComponentRenderer { scope, childModifier ->
                            val rows = scope.stringList("items").orEmpty()
                            Column(
                                childModifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (rows.isEmpty()) {
                                    Text("No records yet", style = MaterialTheme.typography.bodyMedium)
                                } else {
                                    rows.forEach { row ->
                                        Text(row, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        },
                ),
            )
        }
    LaunchedEffect(view) { projection.publish(runtime.state.value) }
    Scaffold(modifier = modifier, topBar = { TopAppBar(title = { Text("Brew · Runtime lab") }) }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("One definition. Two independent drafts.", style = MaterialTheme.typography.titleLarge)
            Text("Revision ${view.definition.revision} · JavaScript runs locally", style = MaterialTheme.typography.bodyMedium)
            A2uiSurface(projection.renderer, A2uiProjection.SCREEN, registry, Modifier.fillMaxWidth(), onMessage = onMessage)
            Text(message, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Definition changes", style = MaterialTheme.typography.titleMedium)
            if ("brews" !in view.definition.collections) {
                Text(
                    "Saved records are optional for this existing application. Enabling them preserves both drafts and the current ratio format.",
                )
                Button(
                    onClick = {
                        enqueue {
                            val current = runtime.state.value.definition
                            runtime.activate(runtime.stage(savedRecordsDefinition(current)))
                            projection.publish(runtime.state.value)
                            message = "Saved records enabled. Existing drafts and ratio formatting were preserved."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Enable saved records") }
            }
            Text("Publish a shared formatting change without resetting either draft.")
            Button(onClick = {
                enqueue {
                    val current = runtime.state.value.definition
                    val widget = current.widgets.getValue("calculator")
                    val precision =
                        if (widget.derived
                                .getValue("ratio")
                                .source
                                .contains("toFixed(3)")
                        ) {
                            2
                        } else {
                            3
                        }
                    val ratio =
                        calculatorDefinition(precision)
                            .widgets
                            .getValue("calculator")
                            .derived
                            .getValue("ratio")
                    val updated = widget.copy(derived = widget.derived + ("ratio" to ratio))
                    runtime.activate(runtime.stage(current.copy(widgets = current.widgets + ("calculator" to updated))))
                    projection.publish(runtime.state.value)
                    message = "Shared definition published. Drafts preserved."
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Publish ratio format update") }
            OutlinedButton(onClick = {
                enqueue {
                    val current = runtime.state.value.definition
                    val invalid = current.widgets.getValue("calculator").copy(actions = emptyMap())
                    runtime.activate(runtime.stage(current.copy(widgets = current.widgets + ("calculator" to invalid))))
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Try an invalid definition") }
            Text(
                "The invalid proposal removes required actions. It must leave the active revision and drafts unchanged.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
