@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.example.taipeibus.data

import com.example.taipeibus.platform.JsMetroParsed
import com.example.taipeibus.platform.PlatformMetroDataSource
import com.example.taipeibus.platform.WebIoBridge
import kotlinx.coroutines.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.khronos.webgl.get

class WebMetroDataSource : PlatformMetroDataSource {

    private val loadMutex = Mutex()
    private var cachedBundle: MetroGeoJsonBundle? = null

    override suspend fun loadMetroBundle(): MetroGeoJsonBundle {
        cachedBundle?.let { return it }
        return loadMutex.withLock {
            cachedBundle?.let { return@withLock it }
            val parsed = WebIoBridge.fetchAndParseMetroJson("assets/taipei_metro.json")
                .await<JsMetroParsed>()

            val routeCount = parsed.routeCount()
            val routes = ArrayList<RawMetroRoute>(routeCount)
            for (i in 0 until routeCount) {
                val name = parsed.routeName(i)
                val segCount = parsed.routeSegmentCount(i)
                val segs = ArrayList<List<Pair<Double, Double>>>(segCount)
                for (j in 0 until segCount) {
                    val flat = parsed.routeSegmentCoords(i, j)
                    val ptCount = flat.length / 2
                    if (ptCount >= 2) {
                        val pts = ArrayList<Pair<Double, Double>>(ptCount)
                        for (k in 0 until ptCount) {
                            pts.add(flat[k * 2] to flat[k * 2 + 1])
                        }
                        segs.add(pts)
                    }
                }
                if (segs.isNotEmpty()) {
                    routes.add(
                        RawMetroRoute(
                            name = name,
                            colorHex = MetroGeoJsonBuilder.resolveMetroLineColorHex(name),
                            segments = segs,
                        ),
                    )
                }
            }

            val stationCount = parsed.stationCount()
            val stations = ArrayList<RawMetroStation>(stationCount)
            for (i in 0 until stationCount) {
                stations.add(
                    RawMetroStation(
                        name = parsed.stationName(i),
                        lon = parsed.stationLon(i),
                        lat = parsed.stationLat(i),
                    ),
                )
            }

            val exitCount = parsed.exitCount()
            val exits = ArrayList<RawMetroExit>(exitCount)
            for (i in 0 until exitCount) {
                val fullName = parsed.exitName(i)
                val rawBadge = parsed.exitBadge(i)
                exits.add(
                    RawMetroExit(
                        fullName = fullName,
                        badge = MetroGeoJsonBuilder.normalizeExitBadge(rawBadge, fullName),
                        lon = parsed.exitLon(i),
                        lat = parsed.exitLat(i),
                    ),
                )
            }

            MetroGeoJsonBuilder.buildBundle(
                routes = routes,
                stations = stations,
                exits = exits,
            ).also { cachedBundle = it }
        }
    }
}
