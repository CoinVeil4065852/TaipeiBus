package com.example.taipeibus.backend.routes

import com.example.taipeibus.backend.state.DemandDrivenPoller
import io.ktor.http.ContentType
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

fun Route.healthRoute(poller: DemandDrivenPoller) {
    get("/healthz") {
        val stats = poller.healthStats()
        val sqliteErrorJson = stats.sqliteError?.let { "\"${escapeJson(it)}\"" } ?: "null"
        val json = """
            {
              "status": "ok",
              "activeSubscribers": ${stats.activeSubscribers},
              "etaWatchers": ${stats.etaWatchers},
              "youBikeWatchers": ${stats.youBikeWatchers},
              "polling": {
                "buses": ${stats.isBusPolling},
                "etas": ${stats.isEtaPolling},
                "youbike": ${stats.isYouBikePolling}
              },
              "storage": {
                "sqliteReady": ${stats.sqliteReady},
                "error": $sqliteErrorJson
              },
              "revision": ${stats.revision},
              "counts": {
                "buses": ${stats.liveBusCount},
                "youbike": ${stats.youBikeCount},
                "arrivalHistory": ${stats.arrivalHistoryCount}
              },
              "lastPollMs": {
                "buses": ${stats.lastBusPollMs},
                "etas": ${stats.lastEtaPollMs},
                "youbike": ${stats.lastYouBikePollMs},
                "static": ${stats.staticGeneratedAtMs}
              }
            }
        """.trimIndent()
        call.respondText(json, ContentType.Application.Json)
    }
}

private fun escapeJson(value: String): String = buildString(value.length + 8) {
    for (ch in value) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 0x20) append(' ') else append(ch)
        }
    }
}
