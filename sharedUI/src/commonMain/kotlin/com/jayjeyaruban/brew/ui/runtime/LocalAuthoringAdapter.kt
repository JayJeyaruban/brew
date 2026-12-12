package com.jayjeyaruban.brew.ui.runtime

/** Platform-owned local inference boundary. The JSON response carries requestId, result, or error. */
interface LocalAuthoringAdapter {
    fun availability(): String

    fun generate(requestId: Long, prompt: String, completion: (String) -> Unit)

    fun cancel(requestId: Long)
}
