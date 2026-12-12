package com.jayjeyaruban.brew.ui.runtime

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.coroutines.resume

@Composable
fun RuntimeHost(graph: AppGraph, modifier: Modifier = Modifier, authoring: LocalAuthoringAdapter? = null) {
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
            RuntimeScreen(ready, authoring)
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
private fun RuntimeScreen(runtime: ApplicationRuntime, authoring: LocalAuthoringAdapter?, modifier: Modifier = Modifier) {
    val view by runtime.state.collectAsState()
    val projection = remember(runtime) { A2uiProjection() }
    val commands = remember(runtime) { Channel<suspend () -> Unit>(64) }
    var message by remember { mutableStateOf("Edits are saved on this device.") }
    var failed by remember { mutableStateOf(false) }
    var failureVersion by remember { mutableIntStateOf(0) }
    var authoringRequest by remember {
        mutableStateOf(
            "Add help text immediately after the existing ratio component, id ratio: in 1:2, the 2 means two units of yield for each one unit of dose.",
        )
    }
    var authoringMessage by remember {
        mutableStateOf(authoring?.availability() ?: "Unavailable on this platform; inference is not sent to a service.")
    }
    var authoringJob by remember { mutableStateOf<Job?>(null) }
    var authoringRequestId by remember { mutableLongStateOf(0L) }
    var pendingAuthoredChange by remember { mutableStateOf<com.jayjeyaruban.brew.runtime.PendingChange?>(null) }
    var authoredReviewDetails by remember { mutableStateOf("") }
    var authoredSource by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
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
            Text(message, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Definition changes", style = MaterialTheme.typography.titleMedium)
            Text("On-device authoring · target: ${view.definition.instances.first().widget}", style = MaterialTheme.typography.titleMedium)
            Text(
                "Only a small additive Text + optional derived calculation proposal is allowed. Saved record values are never included.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = authoringRequest,
                onValueChange = { authoringRequest = it.take(300) },
                label = { Text("Describe one widget addition") },
                modifier = Modifier.fillMaxWidth(),
                enabled = authoringJob == null && pendingAuthoredChange == null,
            )
            Text("Model status: $authoringMessage", style = MaterialTheme.typography.bodySmall)
            if (authoringJob != null) {
                CircularProgressIndicator()
                OutlinedButton(onClick = { authoringJob?.cancel() }) { Text("Cancel generation") }
            } else if (pendingAuthoredChange == null) {
                Button(
                    enabled = authoring?.availability() == "available" && authoringRequest.trim().length >= 3,
                    onClick = {
                        val adapter = authoring ?: return@Button
                        val base = runtime.state.value.definition
                        val widgetId = base.instances.first().widget
                        val request = authoringRequest.trim()
                        val requestId = ++authoringRequestId
                        authoringJob =
                            scope.launch {
                                try {
                                    val prompt = authoringPrompt(request, base, widgetId)
                                    val wire =
                                        withTimeout(90_000) {
                                            suspendCancellableCoroutine<String> { continuation ->
                                                adapter.generate(requestId, prompt) { response ->
                                                    if (continuation.isActive) continuation.resume(response)
                                                }
                                                continuation.invokeOnCancellation { adapter.cancel(requestId) }
                                            }
                                        }
                                    val envelope =
                                        kotlinx.serialization.json.Json
                                            .parseToJsonElement(wire)
                                            .jsonObject
                                    require(
                                        envelope["requestId"]?.jsonPrimitive?.content?.toLongOrNull() == requestId,
                                    ) { "Mismatched model response" }
                                    envelope["error"]?.let { error("On-device model failed: ${it.jsonPrimitive.content}") }
                                    val responseText =
                                        envelope
                                            .getValue("result")
                                            .jsonPrimitive.content
                                            .trim()
                                    val raw =
                                        if (responseText.startsWith("```")) {
                                            val firstLine = responseText.indexOf('\n')
                                            require(firstLine >= 0) { "Malformed fenced proposal" }
                                            responseText.substring(firstLine + 1).removeSuffix("```").trim()
                                        } else {
                                            responseText
                                        }
                                    val authored = mergeAuthoringProposal(raw, base, widgetId)
                                    val staged = runtime.stage(authored.definition, expectedBaseRevision = base.revision)
                                    pendingAuthoredChange = staged
                                    authoredReviewDetails = authored.reviewDetails
                                    authoredSource = authored.generatedSource
                                    authoringMessage = "Proposal ready for review. Nothing has been saved or published."
                                } catch (timeout: TimeoutCancellationException) {
                                    authoringMessage = "Local generation timed out. No changes were staged."
                                } catch (cancelled: CancellationException) {
                                    authoringMessage = "Generation cancelled. No changes were staged."
                                } catch (failure: Exception) {
                                    authoringMessage = failure.message ?: "Proposal rejected; no changes were staged."
                                } finally {
                                    authoringJob = null
                                }
                            }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Generate locally") }
            } else {
                Text("Review: $authoredReviewDetails", style = MaterialTheme.typography.bodyMedium)
                if (authoredSource.isNotBlank()) {
                    Text("Generated JavaScript", style = MaterialTheme.typography.labelLarge)
                    SelectionContainer { Text(authoredSource, style = MaterialTheme.typography.bodySmall) }
                }
                Button(onClick = {
                    enqueue {
                        runtime.activate(requireNotNull(pendingAuthoredChange))
                        pendingAuthoredChange = null
                        projection.publish(runtime.state.value)
                        authoringMessage = "Applied and saved on this device."
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Apply proposal") }
                OutlinedButton(onClick = {
                    pendingAuthoredChange = null
                    authoredSource = ""
                    authoringMessage = "Proposal discarded. No changes were saved."
                }, modifier = Modifier.fillMaxWidth()) { Text("Discard proposal") }
            }
            A2uiSurface(projection.renderer, A2uiProjection.SCREEN, registry, Modifier.fillMaxWidth(), onMessage = onMessage)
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
