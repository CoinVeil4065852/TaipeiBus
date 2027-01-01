package com.example.taipeibus.backend.routes

import com.example.taipeibus.backend.state.BusArrivalTracker
import com.example.taipeibus.backend.storage.BackendSqliteStore
import com.example.taipeibus.proto.v1.ArrivalBusSuggestionsResponse
import com.example.taipeibus.proto.v1.ArrivalHistoryResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

private val HISTORY_PROTO_CONTENT_TYPE = ContentType("application", "x-protobuf")
private const val MS_PER_DAY = 86_400_000L

fun Route.historyRoutes(
    sqliteStore: BackendSqliteStore?,
    retentionDays: Int = BusArrivalTracker.DEFAULT_RETENTION_DAYS,
    apiKey: String? = null,
    clock: () -> Long = System::currentTimeMillis,
) {
    get("/v1/history/bus") {
        if (!checkHistoryApiKey(call, apiKey)) return@get
        val store = sqliteStore
        if (store == null) {
            call.respond(HttpStatusCode.ServiceUnavailable, "Arrival history storage unavailable")
            return@get
        }
        val busId = call.request.queryParameters["busId"].orEmpty().trim()
        if (busId.isEmpty()) {
            call.respond(HttpStatusCode.BadRequest, "Missing busId query parameter")
            return@get
        }

        val now = clock()
        val minAllowedMs = now - retentionDays.toLong() * MS_PER_DAY
        val fromMs = (call.request.queryParameters["fromMs"]?.toLongOrNull() ?: minAllowedMs)
            .coerceAtLeast(minAllowedMs)
        val toMs = (call.request.queryParameters["toMs"]?.toLongOrNull() ?: (now + 60_000L))
            .coerceAtLeast(fromMs)
        val beforeMs = call.request.queryParameters["beforeMs"]?.toLongOrNull()
        val routeId = call.request.queryParameters["routeId"]?.toIntOrNull()?.takeIf { it > 0 }
        val limit = (call.request.queryParameters["limit"]?.toIntOrNull() ?: 100).coerceIn(1, 300)

        val (events, hasMore) = store.queryBusArrivals(
            busIdQuery = busId,
            fromMs = fromMs,
            toMs = toMs,
            beforeMs = beforeMs,
            routeId = routeId,
            limit = limit,
        )
        val nextBeforeMs = if (hasMore && events.isNotEmpty()) events.last().arrived_at_ms else 0L
        val response = ArrivalHistoryResponse(
            server_time_ms = now,
            retention_days = retentionDays,
            events = events,
            has_more = hasMore,
            next_before_ms = nextBeforeMs,
        )
        call.respondBytes(
            bytes = ArrivalHistoryResponse.ADAPTER.encode(response),
            contentType = HISTORY_PROTO_CONTENT_TYPE,
        )
    }

    get("/v1/history/station") {
        if (!checkHistoryApiKey(call, apiKey)) return@get
        val store = sqliteStore
        if (store == null) {
            call.respond(HttpStatusCode.ServiceUnavailable, "Arrival history storage unavailable")
            return@get
        }
        val stopName = call.request.queryParameters["stopName"]?.trim()?.takeIf { it.isNotEmpty() }
        val stopIds = call.request.queryParameters["stopIds"].orEmpty()
            .split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it > 0 }
            .distinct()
        if (stopName == null && stopIds.isEmpty()) {
            call.respond(HttpStatusCode.BadRequest, "Missing stopName or stopIds query parameter")
            return@get
        }

        val now = clock()
        val minAllowedMs = now - retentionDays.toLong() * MS_PER_DAY
        val fromMs = (call.request.queryParameters["fromMs"]?.toLongOrNull() ?: minAllowedMs)
            .coerceAtLeast(minAllowedMs)
        val toMs = (call.request.queryParameters["toMs"]?.toLongOrNull() ?: (now + 60_000L))
            .coerceAtLeast(fromMs)
        val beforeMs = call.request.queryParameters["beforeMs"]?.toLongOrNull()
        val routeId = call.request.queryParameters["routeId"]?.toIntOrNull()?.takeIf { it > 0 }
        val goBack = call.request.queryParameters["goBack"]?.toIntOrNull()?.takeIf { it in 0..2 }
        val limit = (call.request.queryParameters["limit"]?.toIntOrNull() ?: 100).coerceIn(1, 300)

        val (events, hasMore) = store.queryStationArrivals(
            stopName = stopName,
            stopIds = stopIds,
            routeId = routeId,
            goBack = goBack,
            fromMs = fromMs,
            toMs = toMs,
            beforeMs = beforeMs,
            limit = limit,
        )
        val nextBeforeMs = if (hasMore && events.isNotEmpty()) events.last().arrived_at_ms else 0L
        val response = ArrivalHistoryResponse(
            server_time_ms = now,
            retention_days = retentionDays,
            events = events,
            has_more = hasMore,
            next_before_ms = nextBeforeMs,
        )
        call.respondBytes(
            bytes = ArrivalHistoryResponse.ADAPTER.encode(response),
            contentType = HISTORY_PROTO_CONTENT_TYPE,
        )
    }

    get("/v1/history/buses/suggest") {
        if (!checkHistoryApiKey(call, apiKey)) return@get
        val store = sqliteStore
        if (store == null) {
            call.respond(HttpStatusCode.ServiceUnavailable, "Arrival history storage unavailable")
            return@get
        }
        val query = call.request.queryParameters["q"].orEmpty().trim()
        val limit = (call.request.queryParameters["limit"]?.toIntOrNull() ?: 25).coerceIn(1, 50)
        val sinceMs = clock() - retentionDays.toLong() * MS_PER_DAY
        val suggestions = store.suggestBuses(query = query, sinceMs = sinceMs, limit = limit)
        val response = ArrivalBusSuggestionsResponse(buses = suggestions)
        call.respondBytes(
            bytes = ArrivalBusSuggestionsResponse.ADAPTER.encode(response),
            contentType = HISTORY_PROTO_CONTENT_TYPE,
        )
    }
}

private suspend fun checkHistoryApiKey(call: ApplicationCall, expectedApiKey: String?): Boolean {
    if (expectedApiKey.isNullOrBlank()) return true
    val provided = call.request.headers["X-Api-Key"] ?: call.request.queryParameters["apiKey"]
    if (provided != expectedApiKey) {
        call.respond(HttpStatusCode.Unauthorized, "Unauthorized")
        return false
    }
    return true
}
