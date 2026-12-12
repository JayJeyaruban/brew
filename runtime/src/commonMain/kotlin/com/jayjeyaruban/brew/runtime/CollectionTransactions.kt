package com.jayjeyaruban.brew.runtime

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

internal data class CollectionEffect(val patch: JsonObject, val collections: Map<String, List<JsonObject>>, val nextId: Long)

/** Pure validation and identity allocation for collection data and action effects. */
internal object CollectionTransactions {
    const val MAX_COLLECTIONS = 32
    const val MAX_FIELDS = 32
    const val MAX_RECORDS = 512
    const val MAX_INSERTS = 64
    const val MAX_SNAPSHOT = 2_097_152

    fun validateSchemas(definition: AppDefinition) {
        require(definition.collections.size <= MAX_COLLECTIONS) { "Collection limit exceeded" }
        definition.collections.forEach { (name, collection) ->
            identifier(name)
            require(collection.fields.isNotEmpty() && collection.fields.size <= MAX_FIELDS) { "Invalid collection schema" }
            require("id" !in collection.fields) { "Collection field 'id' is reserved" }
            collection.fields.keys.forEach(::identifier)
        }
    }

    fun apply(
        definition: AppDefinition,
        current: Map<String, List<JsonObject>>,
        capability: ActionCapabilities?,
        result: JsonObject,
        firstId: Long,
        writableFields: Set<String>,
    ): CollectionEffect {
        val patch: JsonObject
        val inserts: JsonObject
        if (capability == null) {
            patch = result
            inserts = JsonObject(emptyMap())
        } else {
            require(result.keys == setOf("patch", "inserts")) { "Effect action must return exactly patch and inserts" }
            patch = result["patch"] as? JsonObject ?: error("Invalid patch")
            inserts = result["inserts"] as? JsonObject ?: error("Invalid inserts")
            require(inserts.keys.all { it in capability.inserts }) { "Action attempted an undeclared collection insert" }
            require(inserts.values.all { it is JsonArray }) { "Inserts must be arrays" }
        }
        require(patch.keys.all { it in writableFields }) { "Action attempted an undeclared write" }
        val additions =
            inserts.mapValues { (_, value) ->
                (value as JsonArray).map { it as? JsonObject ?: error("Records must be objects") }
            }
        val total = additions.values.sumOf { it.size }
        require(total <= MAX_INSERTS) { "Transaction insert limit exceeded" }
        require(firstId > 0 && total.toLong() <= Long.MAX_VALUE - firstId) { "Record ID allocator exhausted" }
        var allocated = firstId
        val next = current.toMutableMap()
        additions.forEach { (name, records) ->
            val existing = current.getValue(name)
            require(existing.size + records.size <= MAX_RECORDS) { "Collection is full" }
            val schema = definition.collections.getValue(name)
            next[name] = existing +
                records.map { record ->
                    validateRecord(schema, record, allowId = false)
                    JsonObject(record + ("id" to JsonPrimitive("record-${allocated++}")))
                }
        }
        return CollectionEffect(patch, next, allocated)
    }

    fun validateData(definition: AppDefinition, collections: Map<String, List<JsonObject>>, nextId: Long) {
        require(collections.keys == definition.collections.keys) { "Saved collections do not match definition" }
        require(nextId > 0) { "Invalid record ID allocator" }
        val ids = mutableSetOf<String>()
        val sequenceNumbers = mutableListOf<Long>()
        collections.forEach { (name, records) ->
            require(records.size <= MAX_RECORDS) { "Collection is full" }
            val schema = definition.collections.getValue(name)
            records.forEach { record ->
                validateRecord(schema, record, allowId = true)
                val id = (record.getValue("id") as JsonPrimitive).content
                val number = id.removePrefix("record-").toLongOrNull()
                require(number != null && number > 0 && id == "record-$number") { "Invalid record ID" }
                require(ids.add(id)) { "Duplicate record ID" }
                sequenceNumbers += number
            }
        }
        require(sequenceNumbers.all { it < nextId }) { "Invalid record ID allocator" }
    }

    private fun validateRecord(schema: CollectionDefinition, record: JsonObject, allowId: Boolean) {
        require(record.keys == schema.fields.keys + if (allowId) setOf("id") else emptySet()) {
            "Record fields do not match collection schema"
        }
        schema.fields.forEach { (field, type) ->
            val value = record[field] as? JsonPrimitive
            require(
                value != null &&
                    when (type) {
                        FieldType.STRING -> value.isString
                        FieldType.NUMBER -> !value.isString && value.doubleOrNull?.isFinite() == true
                        FieldType.BOOLEAN -> !value.isString && value.booleanOrNull != null
                    },
            ) { "Invalid record field $field" }
        }
        if (allowId) require((record["id"] as? JsonPrimitive)?.isString == true) { "Invalid record ID" }
    }

    private fun identifier(value: String) {
        require(value.length in 1..64 && value.matches(Regex("[A-Za-z][A-Za-z0-9_]*"))) { "Invalid identifier $value" }
    }
}
