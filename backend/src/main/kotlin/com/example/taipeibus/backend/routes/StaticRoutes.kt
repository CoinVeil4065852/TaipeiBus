package com.example.taipeibus.backend.routes

import com.example.taipeibus.backend.state.CachedBinaryPayload
import com.example.taipeibus.backend.state.DemandDrivenPoller
import com.example.taipeibus.backend.state.LiveStateStore
import com.example.taipeibus.backend.state.StaticDataStore
import com.example.taipeibus.proto.v1.BusSearchResponse
import com.example.taipeibus.proto.v1.StaticManifest
import com.example.taipeibus.shared.TaipeiTrunkRouteAliases
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

private val PROTOBUF_CONTENT_TYPE = ContentType("application", "x-protobuf")

fun Route.staticRoutes(
    staticStore: StaticDataStore,
    liveStore: LiveStateStore,
    poller: DemandDrivenPoller,
    apiKey: String? = null,
) {
    get("/v1/static/manifest") {
        if (!checkApiKey(call, apiKey)) return@get
        var ybPayload = liveStore.youBikeStaticCatalogPayload()
        if (ybPayload == null) {
            poller.ensureYouBikeFresh()
            ybPayload = liveStore.youBikeStaticCatalogPayload()
        }
        val manifest = staticStore.getStaticManifest(ybPayload?.etag.orEmpty())
        call.response.header(HttpHeaders.CacheControl, "no-cache")
        call.respondBytes(
            bytes = StaticManifest.ADAPTER.encode(manifest),
            contentType = PROTOBUF_CONTENT_TYPE,
        )
    }

    get("/v1/static/bundle") {
        if (!checkApiKey(call, apiKey)) return@get
        val payload = staticStore.getStaticBundle()
        respondWithEtag(call, payload, cacheControl = "public, max-age=3600")
    }

    get("/v1/static/shapes") {
        if (!checkApiKey(call, apiKey)) return@get
        val payload = staticStore.getAllRouteShapes()
        respondWithEtag(call, payload, cacheControl = "public, max-age=3600")
    }

    get("/v1/static/youbike") {
        if (!checkApiKey(call, apiKey)) return@get
        var payload = liveStore.youBikeStaticCatalogPayload()
        if (payload == null) {
            poller.ensureYouBikeFresh()
            payload = liveStore.youBikeStaticCatalogPayload()
        }
        if (payload == null) {
            call.respond(HttpStatusCode.ServiceUnavailable, "YouBike catalog unavailable")
            return@get
        }
        respondWithEtag(call, payload, cacheControl = "public, max-age=3600")
    }

    get("/v1/routes/{id}/shape") {
        if (!checkApiKey(call, apiKey)) return@get
        val routeId = call.parameters["id"]?.toIntOrNull()
        if (routeId == null || routeId <= 0) {
            call.respond(HttpStatusCode.BadRequest, "Invalid route id")
            return@get
        }
        val payload = staticStore.getRouteShape(routeId)
        if (payload == null) {
            call.respond(HttpStatusCode.NotFound, "Route shape not found")
            return@get
        }
        respondWithEtag(call, payload, cacheControl = "public, max-age=3600")
    }

    get("/v1/routes/shapes") {
        if (!checkApiKey(call, apiKey)) return@get
        val idsParam = call.request.queryParameters["ids"].orEmpty()
        val ids = idsParam.split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .take(100)
        if (ids.isEmpty()) {
            call.respond(HttpStatusCode.BadRequest, "Missing or invalid ids query parameter")
            return@get
        }
        val payload = staticStore.getBatchRouteShapes(ids)
        respondWithEtag(call, payload, cacheControl = "public, max-age=3600")
    }

    get("/v1/search/buses") {
        if (!checkApiKey(call, apiKey)) return@get
        val query = call.request.queryParameters["q"].orEmpty().trim()
        val limit = (call.request.queryParameters["limit"]?.toIntOrNull() ?: 60).coerceIn(1, 100)
        val allowRouteParam = call.request.queryParameters["allowRoute"].orEmpty()
        val allowRoute = allowRouteParam == "1" || allowRouteParam.equals("true", ignoreCase = true)

        poller.ensureBusesFresh()

        val matchingRouteIds: Set<Int> = if (allowRoute && query.isNotBlank()) {
            val normRouteQ = normalizeRouteQuery(query)
            if (normRouteQ.isNotEmpty()) {
                val catalog = staticStore.getRouteCatalog()
                val ids = HashSet<Int>(8)
                for (meta in catalog.byId.values) {
                    if (TaipeiTrunkRouteAliases.matchesExactRouteOrAlias(
                            normalizeRouteQuery(meta.name_zh),
                            normRouteQ,
                        ) ||
                        (meta.path_attribute_name.isNotBlank() &&
                            normalizeRouteQuery(meta.path_attribute_name) == normRouteQ) ||
                        (meta.name_en.isNotBlank() &&
                            normalizeRouteQuery(meta.name_en) == normRouteQ)
                    ) {
                        ids.add(meta.id)
                        if (meta.path_attribute_id > 0) ids.add(meta.path_attribute_id)
                    }
                }
                ids
            } else {
                emptySet()
            }
        } else {
            emptySet()
        }

        val matches = liveStore.searchBusesByPlate(query, limit, matchingRouteIds)
        val resp = BusSearchResponse(
            server_time_ms = liveStore.current.serverTimeMs,
            buses = matches,
        )
        call.respondBytes(
            bytes = BusSearchResponse.ADAPTER.encode(resp),
            contentType = PROTOBUF_CONTENT_TYPE,
        )
    }
}

private fun normalizeRouteQuery(raw: String): String {
    if (raw.isEmpty()) return ""
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        if (ch == '-' || ch == '_' || ch == '－' || ch == '–' || ch == '—' ||
            ch == '―' || ch == '‐' || ch == '‑' || ch == '−' || ch.isWhitespace()
        ) {
            continue
        }
        val mapped = when {
            ch in 'A'..'Z' -> ch + 32
            ch == '臺' -> '台'
            else -> ch
        }
        sb.append(mapped)
    }
    return sb.toString()
}

private suspend fun checkApiKey(call: ApplicationCall, expectedApiKey: String?): Boolean {
    if (expectedApiKey.isNullOrBlank()) return true
    val provided = call.request.headers["X-Api-Key"] ?: call.request.queryParameters["apiKey"]
    if (provided != expectedApiKey) {
        call.respond(HttpStatusCode.Unauthorized, "Unauthorized")
        return false
    }
    return true
}

private suspend fun respondWithEtag(
    call: ApplicationCall,
    payload: CachedBinaryPayload,
    cacheControl: String,
) {
    call.response.header(HttpHeaders.ETag, payload.etag)
    call.response.header(HttpHeaders.CacheControl, cacheControl)
    val ifNoneMatch = call.request.headers[HttpHeaders.IfNoneMatch]?.trim()
    if (ifNoneMatch != null && (ifNoneMatch == payload.etag || ifNoneMatch == "W/${payload.etag}")) {
        call.respond(HttpStatusCode.NotModified)
        return
    }
    call.respondBytes(
        bytes = payload.bytes,
        contentType = PROTOBUF_CONTENT_TYPE,
    )
}
