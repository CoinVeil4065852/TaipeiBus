package com.example.taipeibus.data.util

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken

internal fun JsonReader.nextStringSafe(): String {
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

internal fun JsonReader.nextDoubleSafe(defaultValue: Double = Double.NaN): Double {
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
