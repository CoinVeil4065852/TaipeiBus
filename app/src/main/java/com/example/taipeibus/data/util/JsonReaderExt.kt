package com.example.taipeibus.data.util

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

        JsonToken.NUMBER -> try {
            nextInt()
        } catch (_: Exception) {
            nextString().toIntOrNull() ?: defaultValue
        }

        JsonToken.STRING -> nextString().toIntOrNull() ?: defaultValue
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

        JsonToken.NUMBER -> try {
            nextDouble()
        } catch (_: Exception) {
            nextString().toDoubleOrNull() ?: defaultValue
        }

        JsonToken.STRING -> nextString().toDoubleOrNull() ?: defaultValue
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

        JsonToken.NUMBER -> try {
            nextDouble().toFloat()
        } catch (_: Exception) {
            nextString().toFloatOrNull() ?: defaultValue
        }

        JsonToken.STRING -> nextString().toFloatOrNull() ?: defaultValue
        else -> {
            skipValue()
            defaultValue
        }
    }
}
