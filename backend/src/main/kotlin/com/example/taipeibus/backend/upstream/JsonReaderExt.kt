package com.example.taipeibus.backend.upstream

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken

fun JsonReader.nextStringSafe(): String {
    return when (peek()) {
        JsonToken.NULL -> {
            nextNull()
            ""
        }
        JsonToken.NUMBER, JsonToken.STRING -> nextString()
        JsonToken.BOOLEAN -> nextBoolean().toString()
        else -> {
            skipValue()
            ""
        }
    }
}

fun JsonReader.nextIntSafe(defaultValue: Int = 0): Int {
    return when (peek()) {
        JsonToken.NULL -> {
            nextNull()
            defaultValue
        }
        JsonToken.NUMBER, JsonToken.STRING -> {
            val raw = nextString().trim()
            raw.toIntOrNull()
                ?: raw.toDoubleOrNull()?.toInt()
                ?: defaultValue
        }
        JsonToken.BOOLEAN -> if (nextBoolean()) 1 else 0
        else -> {
            skipValue()
            defaultValue
        }
    }
}

fun JsonReader.nextDoubleSafe(defaultValue: Double = Double.NaN): Double {
    return when (peek()) {
        JsonToken.NULL -> {
            nextNull()
            defaultValue
        }
        JsonToken.NUMBER, JsonToken.STRING -> {
            val raw = nextString().trim()
            raw.toDoubleOrNull() ?: defaultValue
        }
        else -> {
            skipValue()
            defaultValue
        }
    }
}

fun JsonReader.nextFloatSafe(defaultValue: Float = 0f): Float {
    return when (peek()) {
        JsonToken.NULL -> {
            nextNull()
            defaultValue
        }
        JsonToken.NUMBER, JsonToken.STRING -> {
            val raw = nextString().trim()
            raw.toFloatOrNull()
                ?: raw.toDoubleOrNull()?.toFloat()
                ?: defaultValue
        }
        else -> {
            skipValue()
            defaultValue
        }
    }
}
