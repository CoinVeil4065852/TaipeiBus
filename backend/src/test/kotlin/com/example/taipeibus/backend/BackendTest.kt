package com.example.taipeibus.backend

import com.example.taipeibus.backend.state.BusArrivalTracker
import com.example.taipeibus.backend.state.DemandDrivenPoller
import com.example.taipeibus.backend.state.LiveStateSnapshot
import com.example.taipeibus.backend.state.LiveStateStore
import com.example.taipeibus.backend.state.PollerConfig
import com.example.taipeibus.backend.state.StaticDataStore
import com.example.taipeibus.backend.storage.BackendSqliteStore
import com.example.taipeibus.backend.upstream.BusUpstreamClient
import com.example.taipeibus.backend.upstream.BusUpstreamSource
import com.example.taipeibus.backend.upstream.CompositeBusUpstreamSource
import com.example.taipeibus.backend.upstream.LatLon
import com.example.taipeibus.backend.upstream.LiveBusBatch
import com.example.taipeibus.backend.upstream.NamedBusSource
import com.example.taipeibus.backend.upstream.OsmRoadRouteGenerator
import com.example.taipeibus.backend.upstream.RawBusShape
import com.example.taipeibus.backend.upstream.RawBusStop
import com.example.taipeibus.backend.upstream.RouteCatalogData
import com.example.taipeibus.backend.upstream.RoutePathGenerator
import com.example.taipeibus.backend.upstream.WktSimplifier
import com.example.taipeibus.backend.upstream.YouBikeUpstreamClient
import com.example.taipeibus.backend.upstream.YouBikeUpstreamSource
import com.example.taipeibus.backend.ws.LiveStreamSession
import com.example.taipeibus.proto.v1.ArrivalBusSuggestionsResponse
import com.example.taipeibus.proto.v1.ArrivalHistoryResponse
import com.example.taipeibus.proto.v1.BBox
import com.example.taipeibus.proto.v1.BatchRouteShapesResponse
import com.example.taipeibus.proto.v1.BusArrivalEventRecord
import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.BusSearchResponse
import com.example.taipeibus.proto.v1.ClientMessage
import com.example.taipeibus.proto.v1.EstimateRecord
import com.example.taipeibus.proto.v1.RouteMetaRecord
import com.example.taipeibus.proto.v1.RouteShapeResponse
import com.example.taipeibus.proto.v1.ServerMessage
import com.example.taipeibus.proto.v1.StaticBundle
import com.example.taipeibus.proto.v1.StaticManifest
import com.example.taipeibus.proto.v1.SubRouteShape
import com.example.taipeibus.proto.v1.SubscribeFilter
import com.example.taipeibus.proto.v1.YouBikeRecord
import com.example.taipeibus.proto.v1.YouBikeStaticCatalog
import com.example.taipeibus.shared.CoordPacker
import com.sun.net.httpserver.HttpServer
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readBytes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPOutputStream
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets

private class FakeBusUpstream(
    private val fetchDelayMs: Long = 0L,
) : BusUpstreamSource {
    val routeFetches = AtomicInteger(0)
    val stopFetches = AtomicInteger(0)
    val shapeFetches = AtomicInteger(0)
    val busFetches = AtomicInteger(0)
    val etaFetches = AtomicInteger(0)

    @Volatile
    var returnNotModifiedForBuses: Boolean = false

    @Volatile
    var liveBuses: Map<String, BusRecord> = mapOf(
        "EAA-105" to BusRecord(
            bus_id = "EAA-105",
            main_route_id = 101,
            path_attribute_id = 101,
            go_back = 0,
            lat_e6 = CoordPacker.toE6(25.0462),
            lon_e6 = CoordPacker.toE6(121.5175),
            speed = 28,
            azimuth_x10 = 900,
            car_type = 1,
            duty_status = 1,
            bus_status = 0,
            data_time_epoch_ms = 1_760_000_000_000L,
        ),
        "KKA-202" to BusRecord(
            bus_id = "KKA-202",
            main_route_id = 202,
            path_attribute_id = 202,
            go_back = 1,
            lat_e6 = CoordPacker.toE6(25.0950),
            lon_e6 = CoordPacker.toE6(121.5900),
            speed = 15,
            azimuth_x10 = 1800,
            car_type = 0,
            duty_status = 1,
            bus_status = 0,
            data_time_epoch_ms = 1_760_000_000_000L,
        ),
    )

    @Volatile
    var estimates: Map<Int, List<EstimateRecord>> = mapOf(
        5001 to listOf(
            EstimateRecord(stop_id = 5001, route_id = 101, estimate_seconds = 120, go_back = 0),
            EstimateRecord(stop_id = 5001, route_id = 202, estimate_seconds = 45, go_back = 0),
        ),
    )

    override suspend fun fetchRoutes(): RouteCatalogData {
        routeFetches.incrementAndGet()
        val r101 = RouteMetaRecord(
            id = 101,
            path_attribute_id = 1010,
            name_zh = "307",
            name_en = "307",
            path_attribute_name = "307",
            departure_zh = "撫遠街",
            destination_zh = "板橋前站",
            provider_name = "臺北客運",
        )
        return RouteCatalogData(
            byId = mapOf(101 to r101),
            pathAttrToMainId = mapOf(1010 to 101, 101 to 101),
        )
    }

    override suspend fun fetchStops(): Map<Int, List<RawBusStop>> {
        stopFetches.incrementAndGet()
        return mapOf(
            101 to listOf(
                RawBusStop(
                    id = 5001,
                    routeId = 101,
                    nameZh = "臺北車站(忠孝)",
                    nameEn = "Taipei Main Station",
                    seqNo = 1,
                    goBack = 0,
                    longitude = 121.5175,
                    latitude = 25.0462,
                    address = "忠孝西路一段",
                ),
                RawBusStop(
                    id = 5002,
                    routeId = 101,
                    nameZh = "西門市場",
                    nameEn = "Ximen Market",
                    seqNo = 2,
                    goBack = 0,
                    longitude = 121.5082,
                    latitude = 25.0421,
                    address = "成都路",
                ),
            ),
        )
    }

    override suspend fun fetchShapes(): List<RawBusShape> {
        shapeFetches.incrementAndGet()
        return listOf(
            RawBusShape(
                routeId = 101,
                subRouteId = -1,
                goBack = 0,
                wkt = "LINESTRING (121.5175 25.0462, 121.5150 25.0450, 121.5125 25.0438, 121.5082 25.0421)",
            ),
        )
    }

    override suspend fun fetchLiveBuses(routeCatalog: RouteCatalogData): LiveBusBatch? {
        if (fetchDelayMs > 0) delay(fetchDelayMs)
        busFetches.incrementAndGet()
        if (returnNotModifiedForBuses) return null
        return LiveBusBatch(
            updateTime = "2026-11-02 21:27:06",
            buses = liveBuses,
        )
    }

    override suspend fun fetchEstimates(): Map<Int, List<EstimateRecord>> {
        if (fetchDelayMs > 0) delay(fetchDelayMs)
        etaFetches.incrementAndGet()
        return estimates
    }
}

private class FakeYouBikeUpstream : YouBikeUpstreamSource {
    val fetches = AtomicInteger(0)

    @Volatile
    var stations: Map<String, YouBikeRecord> = mapOf(
        "500101001" to YouBikeRecord(
            station_no = "500101001",
            area_code_num = 0,
            name_tw = "捷運科技大樓站",
            district_tw = "大安區",
            address_tw = "復興南路二段235號前",
            status = 1,
            total_spaces = 28,
            available_bikes = 23,
            ordinary_bikes = 21,
            electric_bikes = 2,
            empty_spaces = 4,
            forbidden_spaces = 1,
            lat_e6 = CoordPacker.toE6(25.0462),
            lon_e6 = CoordPacker.toE6(121.5175),
            updated_at = "2026-11-02 21:49:32",
        ),
    )

    override suspend fun fetchStations(): Map<String, YouBikeRecord> {
        fetches.incrementAndGet()
        return stations
    }
}

class BackendTest {

    @Test
    fun wktSimplifier_parsesSimplifiesAndEncodesPolylines() {
        val raw = listOf(
            LatLon(25.0400, 121.5000),
            LatLon(25.0400, 121.5050), // exact collinear midpoint -> dropped
            LatLon(25.0400, 121.5100),
            LatLon(25.0500, 121.5100), // 90-degree corner -> kept
        )
        val simplified = WktSimplifier.simplify(raw, epsilon = 0.00004)
        assertEquals(3, simplified.size)
        assertEquals(raw.first(), simplified.first())
        assertEquals(raw.last(), simplified.last())

        val encoded = WktSimplifier.parseSimplifyAndEncode(
            "MULTILINESTRING ((121.50 25.04, 121.52 25.05), (121.53 25.06, 121.55 25.07))",
        )
        assertEquals(2, encoded.size)
        val decoded = CoordPacker.decodePolyline(encoded[1]) { lat, lon -> lat to lon }
        assertEquals(2, decoded.size)
        assertEquals(25.07, decoded[1].first, 1e-6)
        assertEquals(121.55, decoded[1].second, 1e-6)
    }

    @Test
    fun youBikeUpstreamClient_acceptsWholeTaiwanAndRejectsOutsideBounds() {
        val sampleJson = """
            [
              {
                "area_code": "00",
                "status": 1,
                "station_no": "500101001",
                "name_tw": "YouBike2.0_捷運科技大樓站",
                "district_tw": "大安區",
                "address_tw": "復興南路二段",
                "parking_spaces": 28,
                "available_spaces": 23,
                "available_spaces_detail": {"yb2": 21, "eyb": 2},
                "empty_spaces": 4,
                "forbidden_spaces": 1,
                "lat": "25.02605",
                "lng": "121.5436",
                "updated_at": "2026-11-02 21:49:32"
              },
              {
                "area_code": "01",
                "status": 1,
                "station_no": "500601001",
                "name_tw": "臺中車站",
                "district_tw": "中區",
                "address_tw": "臺中市",
                "parking_spaces": 20,
                "available_spaces": 10,
                "available_spaces_detail": {"yb2": 10, "eyb": 0},
                "empty_spaces": 10,
                "forbidden_spaces": 0,
                "lat": "24.13785",
                "lng": "120.68337",
                "updated_at": "2026-11-02 21:49:32"
              },
              {
                "area_code": "05",
                "status": 1,
                "station_no": "500201005",
                "name_tw": "板橋火車站",
                "district_tw": "板橋區",
                "address_tw": "站前路",
                "parking_spaces": 30,
                "available_spaces": 3,
                "available_spaces_detail": {"yb2": 0, "eyb": 3},
                "empty_spaces": 27,
                "forbidden_spaces": 0,
                "lat": "25.0145",
                "lng": "121.4637",
                "updated_at": "2026-11-02 21:49:34"
              },
              {
                "area_code": "0A",
                "status": 1,
                "station_no": "501201001",
                "name_tw": "三義火車站",
                "district_tw": "三義鄉",
                "address_tw": "中正路",
                "parking_spaces": 20,
                "available_spaces": 8,
                "available_spaces_detail": {"yb2": 6, "eyb": 2},
                "empty_spaces": 12,
                "forbidden_spaces": 0,
                "lat": "24.4201",
                "lng": "120.7740",
                "updated_at": "2026-11-02 21:49:35"
              },
              {
                "area_code": "12",
                "status": 1,
                "station_no": "501202001",
                "name_tw": "捷運美麗島站",
                "district_tw": "新興區",
                "address_tw": "中山一路",
                "parking_spaces": 40,
                "available_spaces": 15,
                "available_spaces_detail": {"yb2": 10, "eyb": 5},
                "empty_spaces": 25,
                "forbidden_spaces": 0,
                "lat": "22.63139",
                "lng": "120.30195",
                "updated_at": "2026-11-02 21:49:36"
              },
              {
                "area_code": "99",
                "status": 1,
                "station_no": "999999999",
                "name_tw": "Tokyo Outside",
                "district_tw": "Shibuya",
                "address_tw": "Outside Taiwan",
                "parking_spaces": 10,
                "available_spaces": 5,
                "available_spaces_detail": {"yb2": 5, "eyb": 0},
                "empty_spaces": 5,
                "forbidden_spaces": 0,
                "lat": "35.6762",
                "lng": "139.6503",
                "updated_at": "2026-11-02 21:49:37"
              }
            ]
        """.trimIndent()

        val parsed = YouBikeUpstreamClient.parseStationsFromJsonString(sampleJson)
        assertEquals(5, parsed.size)
        assertTrue(parsed.containsKey("500101001"))
        assertTrue(parsed.containsKey("500601001"))
        assertTrue(parsed.containsKey("500201005"))
        assertTrue(parsed.containsKey("501201001"))
        assertTrue(parsed.containsKey("501202001"))
        assertFalse(parsed.containsKey("999999999"))
        assertEquals("捷運科技大樓站", parsed["500101001"]!!.name_tw)
        assertEquals(0, parsed["500101001"]!!.area_code_num)
        assertEquals(1, parsed["500601001"]!!.area_code_num)
        assertEquals(5, parsed["500201005"]!!.area_code_num)
        assertEquals(10, parsed["501201001"]!!.area_code_num)
        assertEquals(18, parsed["501202001"]!!.area_code_num)
    }

    @Test
    fun demandDrivenPoller_startsOnFirstSubscriber_deduplicatesWakeups_andStopsWhenIdle() = runBlocking {
        val nowMs = AtomicLong(1_000_000L)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val fakeBus = FakeBusUpstream(fetchDelayMs = 40L)
            val fakeYb = FakeYouBikeUpstream()
            val staticStore = StaticDataStore(fakeBus, clock = nowMs::get)
            val liveStore = LiveStateStore(clock = nowMs::get)
            val poller = DemandDrivenPoller(
                scope = scope,
                busUpstream = fakeBus,
                youBikeUpstream = fakeYb,
                staticStore = staticStore,
                liveStore = liveStore,
                config = PollerConfig(
                    busPollIntervalMs = 100L,
                    etaPollIntervalMs = 100L,
                    youBikePollIntervalMs = 100L,
                    idleGraceMs = 200L,
                ),
                clock = nowMs::get,
            )

            // 1. Zero upstream polls before any subscriber
            delay(50L)
            assertEquals(0, fakeBus.busFetches.get())
            assertEquals(0, fakeBus.etaFetches.get())
            assertEquals(0, fakeYb.fetches.get())
            assertFalse(poller.healthStats().isBusPolling)

            // 2. Concurrent single-flight wakeups deduplicate into 1 upstream fetch
            val results = (1..5).map { async { poller.ensureBusesFresh() } }
            results.awaitAll()
            assertEquals(1, fakeBus.busFetches.get())

            // 3. Subscriber connects and enables ETA & YouBike
            val lease = poller.acquireSession()
            lease.updateInterest(needsEta = true, needsYouBike = true)
            delay(160L)
            assertTrue(poller.healthStats().isBusPolling)
            assertTrue(fakeBus.etaFetches.get() >= 1)
            assertTrue(fakeYb.fetches.get() >= 1)

            // 4. Subscriber disconnects and clock advances past idleGraceMs -> loops stop cleanly
            lease.close()
            nowMs.addAndGet(500L)
            delay(250L)
            val statsAfterIdle = poller.healthStats()
            assertEquals(0, statsAfterIdle.activeSubscribers)
            assertFalse(statsAfterIdle.isBusPolling)
            assertFalse(statsAfterIdle.isEtaPolling)
            assertFalse(statsAfterIdle.isYouBikePolling)

            val fetchesAfterStop = fakeBus.busFetches.get()
            delay(180L)
            assertEquals(fetchesAfterStop, fakeBus.busFetches.get())

            // 5. HTTP 304 Not Modified (null upstream result) does not bump revision or emit spurious updates
            val revBefore304 = liveStore.current.revision
            fakeBus.returnNotModifiedForBuses = true
            poller.forceRefreshAll(includeEta = false, includeYouBike = false)
            assertEquals(revBefore304, liveStore.current.revision)

            // 6. Real upstream change immediately bumps revision
            fakeBus.returnNotModifiedForBuses = false
            poller.forceRefreshAll(includeEta = false, includeYouBike = false)
            assertEquals(revBefore304 + 1L, liveStore.current.revision)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun liveStreamSession_emitsSnapshot_minimalDeltas_noopOnUnchanged_andPanEnterExit() {
        val store = LiveStateStore(clock = { 1_760_000_000_000L })
        val busInView = BusRecord(
            bus_id = "BUS-A",
            main_route_id = 101,
            path_attribute_id = 101,
            go_back = 0,
            lat_e6 = CoordPacker.toE6(25.0462),
            lon_e6 = CoordPacker.toE6(121.5175),
            speed = 20,
            azimuth_x10 = 900,
        )
        val busOutView = BusRecord(
            bus_id = "BUS-B",
            main_route_id = 202,
            path_attribute_id = 202,
            go_back = 0,
            lat_e6 = CoordPacker.toE6(25.1200),
            lon_e6 = CoordPacker.toE6(121.6200),
            speed = 30,
            azimuth_x10 = 1800,
        )
        val busPinnedOutView = BusRecord(
            bus_id = "BUS-PIN",
            main_route_id = 303,
            path_attribute_id = 303,
            go_back = 0,
            lat_e6 = CoordPacker.toE6(25.1300),
            lon_e6 = CoordPacker.toE6(121.6300),
            speed = 10,
            azimuth_x10 = 450,
        )

        store.updateBuses(
            updateTime = "2026-11-02 21:27:06",
            buses = mapOf(
                busInView.bus_id to busInView,
                busOutView.bus_id to busOutView,
                busPinnedOutView.bus_id to busPinnedOutView,
            ),
        )
        store.updateEstimates(
            mapOf(
                5001 to listOf(
                    EstimateRecord(stop_id = 5001, route_id = 101, estimate_seconds = 120, go_back = 0),
                    EstimateRecord(stop_id = 5001, route_id = 202, estimate_seconds = 40, go_back = 0),
                ),
            ),
        )

        val session = LiveStreamSession()
        val filter1 = SubscribeFilter(
            bbox = BBox(
                min_lat_e6 = CoordPacker.toE6(25.02),
                min_lon_e6 = CoordPacker.toE6(121.50),
                max_lat_e6 = CoordPacker.toE6(25.07),
                max_lon_e6 = CoordPacker.toE6(121.55),
            ),
            zoom_level = 14.0f,
            pinned_route_ids = listOf(303),
            watch_stop_ids = listOf(5001),
            watch_eta_route_id = 101,
            enable_buses = true,
            include_all_buses = true,
            enable_youbike = false,
        )
        session.updateFilter(filter1)

        // 1. Initial snapshot contains BUS-A (in bbox), BUS-PIN (pinned route), and route 101 ETA
        val msg1 = session.computeNextMessage(store.current)
        assertNotNull(msg1?.snapshot)
        assertEquals(setOf("BUS-A", "BUS-PIN"), msg1!!.snapshot!!.buses.map { it.bus_id }.toSet())
        assertEquals(1, msg1.snapshot!!.estimates.size)
        assertEquals(120, msg1.snapshot!!.estimates.single().estimate_seconds)

        // 2. Identical state produces null (no-op)
        assertNull(session.computeNextMessage(store.current))

        // 3. Only BUS-B (outside bbox) changes -> still null for this client!
        val movedOutBus = busOutView.copy(lat_e6 = CoordPacker.toE6(25.1210))
        store.updateBuses(
            updateTime = "2026-11-02 21:27:12",
            buses = mapOf(
                busInView.bus_id to busInView,
                movedOutBus.bus_id to movedOutBus,
                busPinnedOutView.bus_id to busPinnedOutView,
            ),
        )
        assertNull(session.computeNextMessage(store.current))

        // 4. BUS-A moves -> delta contains ONLY BUS-A upsert
        val movedInBus = busInView.copy(lat_e6 = CoordPacker.toE6(25.0470))
        store.updateBuses(
            updateTime = "2026-11-02 21:27:18",
            buses = mapOf(
                movedInBus.bus_id to movedInBus,
                movedOutBus.bus_id to movedOutBus,
                busPinnedOutView.bus_id to busPinnedOutView,
            ),
        )
        val msg4 = session.computeNextMessage(store.current)
        assertNotNull(msg4?.delta)
        assertEquals(listOf("BUS-A"), msg4!!.delta!!.bus_upserts.map { it.bus_id })
        assertTrue(msg4.delta!!.bus_removals.isEmpty())

        // 5. Pan bbox to cover BUS-B instead of BUS-A -> BUS-B enters as upsert, BUS-A exits as removal
        session.updateFilter(
            filter1.copy(
                bbox = BBox(
                    min_lat_e6 = CoordPacker.toE6(25.10),
                    min_lon_e6 = CoordPacker.toE6(121.60),
                    max_lat_e6 = CoordPacker.toE6(25.15),
                    max_lon_e6 = CoordPacker.toE6(121.65),
                ),
            ),
        )
        val msg5 = session.computeNextMessage(store.current)
        assertNotNull(msg5?.delta)
        assertEquals(listOf("BUS-B"), msg5!!.delta!!.bus_upserts.map { it.bus_id })
        assertEquals(listOf("BUS-A"), msg5.delta!!.bus_removals)

        // 6. Zoom out to 10.5 keeps buses visible; below 10.5 (9.5) -> BUS-B exits, BUS-PIN stays
        session.updateFilter(
            filter1.copy(
                bbox = BBox(
                    min_lat_e6 = CoordPacker.toE6(24.90),
                    min_lon_e6 = CoordPacker.toE6(121.30),
                    max_lat_e6 = CoordPacker.toE6(25.30),
                    max_lon_e6 = CoordPacker.toE6(121.80),
                ),
                zoom_level = 9.5f,
            ),
        )
        val msg6 = session.computeNextMessage(store.current)
        assertNotNull(msg6?.delta)
        assertTrue(msg6!!.delta!!.bus_upserts.isEmpty())
        assertEquals(listOf("BUS-B"), msg6.delta!!.bus_removals)
    }

    @Test
    fun liveStreamSession_supportsSlimYouBike_routeActiveCounts_retainCache_andImmediatePush() {
        val nowMs = AtomicLong(10_000L)
        val store = LiveStateStore(clock = nowMs::get)
        val busA = BusRecord(
            bus_id = "BUS-A",
            main_route_id = 101,
            path_attribute_id = 101,
            go_back = 0,
            lat_e6 = CoordPacker.toE6(25.0462),
            lon_e6 = CoordPacker.toE6(121.5175),
        )
        val busB = BusRecord(
            bus_id = "BUS-B",
            main_route_id = 202,
            path_attribute_id = 202,
            go_back = 1,
            lat_e6 = CoordPacker.toE6(25.1200),
            lon_e6 = CoordPacker.toE6(121.6200),
        )
        val yb1 = YouBikeRecord(
            station_no = "500101001",
            area_code_num = 0,
            name_tw = "捷運科技大樓站",
            district_tw = "大安區",
            address_tw = "復興南路二段",
            status = 1,
            total_spaces = 28,
            available_bikes = 12,
            ordinary_bikes = 10,
            electric_bikes = 2,
            empty_spaces = 16,
            lat_e6 = CoordPacker.toE6(25.0462),
            lon_e6 = CoordPacker.toE6(121.5175),
            updated_at = "2026-11-02 21:49:32",
        )

        store.updateBuses("2026-11-02 21:27:06", mapOf(busA.bus_id to busA, busB.bus_id to busB))
        store.updateYouBike(mapOf(yb1.station_no to yb1))

        val session = LiveStreamSession()
        val filter = SubscribeFilter(
            bbox = BBox(
                min_lat_e6 = CoordPacker.toE6(25.02),
                min_lon_e6 = CoordPacker.toE6(121.50),
                max_lat_e6 = CoordPacker.toE6(25.07),
                max_lon_e6 = CoordPacker.toE6(121.55),
            ),
            zoom_level = 14.0f,
            enable_buses = true,
            include_all_buses = true,
            enable_youbike = true,
            slim_youbike = true,
            retain_viewport_cache = true,
        )
        session.updateFilter(filter)

        // 1. Initial snapshot contains citywide route_active_counts & slim youbike_availability
        val snapMsg = session.computeNextMessage(store.current)!!
        val snap = snapMsg.snapshot!!
        assertTrue(snap.youbike_stations.isEmpty())
        assertEquals(1, snap.youbike_availability.size)
        assertEquals(12, snap.youbike_availability.single().available_bikes)
        val countsById = snap.route_active_counts.associateBy { it.main_route_id }
        assertEquals(1, countsById[101]?.go_count)
        assertEquals(1, countsById[202]?.back_count)

        // 2. Move busA even 1 second later -> pushed IMMEDIATELY with zero throttle
        nowMs.addAndGet(1_000L)
        store.updateBuses("2026-11-02 21:27:07", mapOf(busA.bus_id to busA.copy(speed = 40), busB.bus_id to busB))
        val delta1 = session.computeNextMessage(store.current)!!.delta!!
        assertEquals(listOf("BUS-A"), delta1.bus_upserts.map { it.bus_id })
        assertEquals(40, delta1.bus_upserts.single().speed)

        // 3. YouBike update 1 second later -> slim availability pushed IMMEDIATELY
        nowMs.addAndGet(1_000L)
        store.updateYouBike(mapOf(yb1.station_no to yb1.copy(available_bikes = 11, empty_spaces = 17)))
        val ybDelta = session.computeNextMessage(store.current)!!.delta!!
        assertTrue(ybDelta.youbike_upserts.isEmpty())
        assertEquals(1, ybDelta.youbike_availability_upserts.size)
        assertEquals(11, ybDelta.youbike_availability_upserts.single().available_bikes)

        // 4. Pan away with retain_viewport_cache=true -> BUS-A and YouBike NOT emitted in removals,
        //    while BUS-B enters immediately
        session.updateFilter(
            filter.copy(
                bbox = BBox(
                    min_lat_e6 = CoordPacker.toE6(25.10),
                    min_lon_e6 = CoordPacker.toE6(121.60),
                    max_lat_e6 = CoordPacker.toE6(25.15),
                    max_lon_e6 = CoordPacker.toE6(121.65),
                ),
            ),
        )
        val panDelta = session.computeNextMessage(store.current)!!.delta!!
        assertEquals(listOf("BUS-B"), panDelta.bus_upserts.map { it.bus_id })
        assertTrue(panDelta.bus_removals.isEmpty())
        assertTrue(panDelta.youbike_removals.isEmpty())

        // 5. BUS-B goes offline (removed from snapshot.buses) -> removal emitted & route 202 zeroed out immediately
        nowMs.addAndGet(1_000L)
        store.updateBuses("2026-11-02 21:27:09", mapOf(busA.bus_id to busA))
        val offlineDelta = session.computeNextMessage(store.current)!!.delta!!
        assertEquals(listOf("BUS-B"), offlineDelta.bus_removals)
        val zeroed202 = offlineDelta.route_active_counts.firstOrNull { it.main_route_id == 202 }
        assertNotNull(zeroed202)
        assertEquals(0, zeroed202!!.go_count)
        assertEquals(0, zeroed202.back_count)
    }

    @Test
    fun httpAndWebSocketRoutes_serveEtagStaticBundle_shapes_search_andLiveDeltas() = testApplication {
        val fakeBus = FakeBusUpstream()
        val fakeYb = FakeYouBikeUpstream()
        application {
            taipeiBusBackendModule(
                busUpstream = fakeBus,
                youBikeUpstream = fakeYb,
                config = BackendConfig(
                    busPollIntervalMs = 150L,
                    etaPollIntervalMs = 150L,
                    youBikePollIntervalMs = 150L,
                    idleGraceMs = 500L,
                ),
            )
        }

        // 1. Static bundle with ETag -> 200 then 304
        val bundleResp = client.get("/v1/static/bundle")
        assertEquals(HttpStatusCode.OK, bundleResp.status)
        val etag = bundleResp.headers[HttpHeaders.ETag]
        assertNotNull(etag)
        val bundle = StaticBundle.ADAPTER.decode(bundleResp.bodyAsBytes())
        assertEquals(1, bundle.routes.size)
        assertEquals("307", bundle.routes.single().name_zh)
        assertEquals(1, bundle.route_stops.size)
        assertEquals(2, bundle.stop_catalog.size)

        val bundle304 = client.get("/v1/static/bundle") {
            header(HttpHeaders.IfNoneMatch, etag!!)
        }
        assertEquals(HttpStatusCode.NotModified, bundle304.status)

        // 2. Single & batch route shapes with ETag
        val shapeResp = client.get("/v1/routes/101/shape")
        assertEquals(HttpStatusCode.OK, shapeResp.status)
        val shapeProto = RouteShapeResponse.ADAPTER.decode(shapeResp.bodyAsBytes())
        assertEquals(101, shapeProto.route_id)
        assertEquals(1, shapeProto.shapes.size)

        val batchResp = client.get("/v1/routes/shapes?ids=101,1010")
        assertEquals(HttpStatusCode.OK, batchResp.status)
        val batchProto = BatchRouteShapesResponse.ADAPTER.decode(batchResp.bodyAsBytes())
        assertEquals(1, batchProto.routes.size)

        // 3. Bus license plate search (plate, blank query, and route-name match)
        val searchResp = client.get("/v1/search/buses?q=eaa105")
        assertEquals(HttpStatusCode.OK, searchResp.status)
        val searchProto = BusSearchResponse.ADAPTER.decode(searchResp.bodyAsBytes())
        assertEquals(listOf("EAA-105"), searchProto.buses.map { it.bus_id })

        val blankSearchResp = client.get("/v1/search/buses?q=")
        assertEquals(HttpStatusCode.OK, blankSearchResp.status)
        val blankSearchProto = BusSearchResponse.ADAPTER.decode(blankSearchResp.bodyAsBytes())
        assertEquals(2, blankSearchProto.buses.size)

        val routeSearchResp = client.get("/v1/search/buses?q=307&allowRoute=1")
        assertEquals(HttpStatusCode.OK, routeSearchResp.status)
        val routeSearchProto = BusSearchResponse.ADAPTER.decode(routeSearchResp.bodyAsBytes())
        assertEquals(listOf("EAA-105"), routeSearchProto.buses.map { it.bus_id })

        // 3b. Static YouBike catalog with ETag -> 200 then 304
        val ybStaticResp = client.get("/v1/static/youbike")
        assertEquals(HttpStatusCode.OK, ybStaticResp.status)
        val ybEtag = ybStaticResp.headers[HttpHeaders.ETag]
        assertNotNull(ybEtag)
        val ybCatalog = YouBikeStaticCatalog.ADAPTER.decode(ybStaticResp.bodyAsBytes())
        assertEquals(1, ybCatalog.stations.size)
        assertEquals("500101001", ybCatalog.stations.single().station_no)
        assertEquals("大安區", ybCatalog.districts[ybCatalog.stations.single().district_idx])

        val ybStatic304 = client.get("/v1/static/youbike") {
            header(HttpHeaders.IfNoneMatch, ybEtag!!)
        }
        assertEquals(HttpStatusCode.NotModified, ybStatic304.status)

        // 4. Healthz
        val healthResp = client.get("/healthz")
        assertEquals(HttpStatusCode.OK, healthResp.status)
        assertTrue(healthResp.bodyAsText().contains("\"status\": \"ok\""))

        // 5. WebSocket live snapshot & incremental delta
        val wsClient = createClient {
            install(ClientWebSockets)
        }
        val receivedDelta = CompletableDeferred<ServerMessage>()
        wsClient.webSocket("/v1/live") {
            val sub = ClientMessage(
                subscribe = SubscribeFilter(
                    bbox = BBox(
                        min_lat_e6 = CoordPacker.toE6(25.02),
                        min_lon_e6 = CoordPacker.toE6(121.50),
                        max_lat_e6 = CoordPacker.toE6(25.07),
                        max_lon_e6 = CoordPacker.toE6(121.55),
                    ),
                    zoom_level = 14.5f,
                    watch_stop_ids = listOf(5001),
                    enable_buses = true,
                    include_all_buses = true,
                    enable_youbike = true,
                ),
            )
            send(Frame.Binary(true, ClientMessage.ADAPTER.encode(sub)))

            val firstFrame = incoming.receive() as Frame.Binary
            val firstMsg = ServerMessage.ADAPTER.decode(firstFrame.readBytes())
            assertNotNull(firstMsg.snapshot)
            assertEquals(listOf("EAA-105"), firstMsg.snapshot!!.buses.map { it.bus_id })

            // Move bus in fake upstream so next poll produces a delta
            fakeBus.liveBuses = fakeBus.liveBuses + (
                "EAA-105" to fakeBus.liveBuses["EAA-105"]!!.copy(
                    lat_e6 = CoordPacker.toE6(25.0480),
                )
            )

            // Wait for delta containing the moved bus (ETA/YouBike deltas may arrive first)
            kotlinx.coroutines.withTimeout(5_000L) {
                while (true) {
                    val frame = incoming.receive() as Frame.Binary
                    val msg = ServerMessage.ADAPTER.decode(frame.readBytes())
                    if (msg.delta != null && msg.delta!!.bus_upserts.any { it.bus_id == "EAA-105" }) {
                        receivedDelta.complete(msg)
                        break
                    }
                }
            }
        }
        val deltaMsg = receivedDelta.await()
        assertEquals(CoordPacker.toE6(25.0480), deltaMsg.delta!!.bus_upserts.single().lat_e6)
    }

    @Test
    fun compositeBusUpstreamSource_mergesTaipeiAndNewTaipei_deduplicatesOverlapPlates_andHandlesPartial304AndFailures() = runBlocking {
        val tpRoute = RouteMetaRecord(
            id = 101,
            path_attribute_id = 1010,
            name_zh = "307",
            name_en = "307",
            path_attribute_name = "307",
            departure_zh = "撫遠街",
            destination_zh = "板橋前站",
            provider_name = "臺北客運",
        )
        val ntRoute = RouteMetaRecord(
            id = 16906,
            path_attribute_id = 158033,
            name_zh = "F623",
            name_en = "F623",
            path_attribute_name = "F623",
            departure_zh = "三鶯國民運動中心",
            destination_zh = "福慶宮",
            provider_name = "三峽區公所",
        )

        var tpBusBatch: LiveBusBatch? = LiveBusBatch(
            updateTime = "2026/12/11 11:32:00",
            buses = mapOf(
                "EAA-105" to BusRecord(
                    bus_id = "EAA-105",
                    main_route_id = 101,
                    path_attribute_id = 1010,
                    go_back = 0,
                    lat_e6 = CoordPacker.toE6(25.0462),
                    lon_e6 = CoordPacker.toE6(121.5175),
                    data_time_epoch_ms = 1_760_000_000_000L,
                ),
                "665-U3" to BusRecord(
                    bus_id = "665-U3",
                    main_route_id = 0,
                    path_attribute_id = 0,
                    route_name_fallback = "665-U3",
                    go_back = 2,
                    lat_e6 = CoordPacker.toE6(25.0400),
                    lon_e6 = CoordPacker.toE6(121.5100),
                    data_time_epoch_ms = 1_760_000_000_000L,
                ),
            ),
        )
        var ntBusBatch: LiveBusBatch? = LiveBusBatch(
            updateTime = "2026/12/11 11:32:05",
            buses = mapOf(
                "058-U7" to BusRecord(
                    bus_id = "058-U7",
                    main_route_id = 16906,
                    path_attribute_id = 158033,
                    go_back = 1,
                    lat_e6 = CoordPacker.toE6(25.0048),
                    lon_e6 = CoordPacker.toE6(121.5042),
                    data_time_epoch_ms = 1_760_000_005_000L,
                ),
                "665-U3" to BusRecord(
                    bus_id = "665-U3",
                    main_route_id = 16906,
                    path_attribute_id = 158033,
                    go_back = 0,
                    lat_e6 = CoordPacker.toE6(25.0050),
                    lon_e6 = CoordPacker.toE6(121.5050),
                    data_time_epoch_ms = 1_760_000_540_000L, // +9 min fresher than TP
                ),
            ),
        )
        var tpThrowBus = false
        var ntThrowBus = false

        var tpEstimates: Map<Int, List<EstimateRecord>>? = mapOf(
            5001 to listOf(EstimateRecord(stop_id = 5001, route_id = 101, estimate_seconds = 120, go_back = 0)),
        )
        var ntEstimates: Map<Int, List<EstimateRecord>>? = mapOf(
            213893 to listOf(EstimateRecord(stop_id = 213893, route_id = 16906, estimate_seconds = 45, go_back = 0)),
        )
        var tpThrowEta = false
        var ntThrowEta = false

        val tpCatalog = RouteCatalogData(
            byId = mapOf(101 to tpRoute),
            pathAttrToMainId = mapOf(1010 to 101, 101 to 101),
        )
        val ntCatalog = RouteCatalogData(
            byId = mapOf(16906 to ntRoute),
            pathAttrToMainId = mapOf(158033 to 16906, 16906 to 16906),
        )

        val tpSource = ConfigurableFakeBusUpstream(
            routeCatalog = tpCatalog,
            stops = mapOf(
                101 to listOf(
                    RawBusStop(
                        id = 5001,
                        routeId = 101,
                        nameZh = "臺北車站",
                        nameEn = "Taipei Main Station",
                        seqNo = 1,
                        goBack = 0,
                        longitude = 121.5175,
                        latitude = 25.0462,
                        address = "忠孝西路",
                    ),
                ),
            ),
            shapes = listOf(
                RawBusShape(
                    routeId = 101,
                    subRouteId = -1,
                    goBack = 0,
                    wkt = "LINESTRING (121.5175 25.0462, 121.5100 25.0420)",
                ),
            ),
            liveBusProvider = {
                if (tpThrowBus) throw IllegalStateException("TP bus feed timeout")
                tpBusBatch
            },
            estimateProvider = {
                if (tpThrowEta) throw IllegalStateException("TP ETA feed timeout")
                tpEstimates
            },
        )
        val ntSource = ConfigurableFakeBusUpstream(
            routeCatalog = ntCatalog,
            stops = mapOf(
                16906 to listOf(
                    RawBusStop(
                        id = 213893,
                        routeId = 16906,
                        nameZh = "臺北車站",
                        nameEn = "Taipei Main Station",
                        seqNo = 1,
                        goBack = 0,
                        longitude = 121.5176,
                        latitude = 25.0463,
                        address = "忠孝西路",
                    ),
                    RawBusStop(
                        id = 213894,
                        routeId = 16906,
                        nameZh = "福慶宮",
                        nameEn = "Fuqing Temple",
                        seqNo = 2,
                        goBack = 0,
                        longitude = 121.3700,
                        latitude = 24.9300,
                        address = "新北市三峽區",
                    ),
                ),
            ),
            shapes = listOf(
                RawBusShape(
                    routeId = 16906,
                    subRouteId = 158033,
                    goBack = 0,
                    wkt = "LINESTRING (121.5176 25.0463, 121.3700 24.9300)",
                ),
            ),
            liveBusProvider = {
                if (ntThrowBus) throw IllegalStateException("NT bus feed timeout")
                ntBusBatch
            },
            estimateProvider = {
                if (ntThrowEta) throw IllegalStateException("NT ETA feed timeout")
                ntEstimates
            },
        )

        val nowMs = AtomicLong(1_000_000L)
        val composite = CompositeBusUpstreamSource(
            sources = listOf(
                NamedBusSource("taipei", tpSource),
                NamedBusSource("newtaipei", ntSource),
            ),
            clock = nowMs::get,
            staleFeedExpiryMs = 300_000L,
        )

        // 1. StaticDataStore merges routes, shared stop catalog entries, and New Taipei shapes
        val staticStore = StaticDataStore(composite, clock = nowMs::get)
        val bundle = StaticBundle.ADAPTER.decode(staticStore.getStaticBundle().bytes)
        assertEquals(setOf(101, 16906), bundle.routes.map { it.id }.toSet())
        val taipeiStationEntry = bundle.stop_catalog.first { bundle.stop_names_zh[it.name_zh_idx] == "臺北車站" }
        assertEquals(2, taipeiStationEntry.route_count)
        assertTrue(taipeiStationEntry.sample_route_names.containsAll(listOf("307", "F623")))
        assertNotNull(staticStore.getRouteShape(16906))
        assertNotNull(staticStore.getRouteShape(158033))

        // 2. pickFresherBus handles within-60s unresolved vs resolved and >60s newer ties
        val resolvedOlder = BusRecord(bus_id = "665-U3", main_route_id = 101, data_time_epoch_ms = 1_500_000L)
        val unresolvedSlightlyNewer = BusRecord(bus_id = "665-U3", main_route_id = 0, data_time_epoch_ms = 1_510_000L)
        assertEquals(101, CompositeBusUpstreamSource.pickFresherBus(resolvedOlder, unresolvedSlightlyNewer).main_route_id)
        assertEquals(101, CompositeBusUpstreamSource.pickFresherBus(unresolvedSlightlyNewer, resolvedOlder).main_route_id)

        // 3. Initial live fetch merges both feeds and picks fresher resolved 665-U3
        val catalog = staticStore.getRouteCatalog()
        val batch1 = composite.fetchLiveBuses(catalog)!!
        assertEquals("2026/12/11 11:32:05", batch1.updateTime)
        assertEquals(setOf("EAA-105", "058-U7", "665-U3"), batch1.buses.keys)
        assertEquals(16906, batch1.buses["665-U3"]!!.main_route_id)

        val est1 = composite.fetchEstimates()!!
        assertEquals(setOf(5001, 213893), est1.keys)

        // 4. Partial 304: TP returns null (304), NT updates -> merged result retains TP buses/estimates
        tpBusBatch = null
        ntBusBatch = LiveBusBatch(
            updateTime = "2026/12/11 11:32:10",
            buses = mapOf(
                "058-U7" to BusRecord(
                    bus_id = "058-U7",
                    main_route_id = 16906,
                    path_attribute_id = 158033,
                    go_back = 1,
                    speed = 35,
                    data_time_epoch_ms = 1_760_000_010_000L,
                ),
            ),
        )
        val batch2 = composite.fetchLiveBuses(catalog)!!
        assertTrue(batch2.buses.containsKey("EAA-105"))
        assertEquals(35, batch2.buses["058-U7"]!!.speed)

        tpEstimates = null
        ntEstimates = mapOf(
            213893 to listOf(EstimateRecord(stop_id = 213893, route_id = 16906, estimate_seconds = 30, go_back = 0)),
        )
        val est2 = composite.fetchEstimates()!!
        assertEquals(120, est2[5001]!!.single().estimate_seconds)
        assertEquals(30, est2[213893]!!.single().estimate_seconds)

        // 5. Both return 304 -> returns null
        ntBusBatch = null
        assertNull(composite.fetchLiveBuses(catalog))
        ntEstimates = null
        assertNull(composite.fetchEstimates())

        // 6. Partial failure within staleFeedExpiryMs keeps cached feed; past expiry evicts stale feed
        tpThrowBus = true
        tpThrowEta = true
        nowMs.addAndGet(10_000L)
        assertNull(composite.fetchLiveBuses(catalog)) // TP cached within 300s, NT 304 -> no-op
        nowMs.addAndGet(305_000L) // Exceeds 300s staleFeedExpiryMs for TP while NT still returns 304
        val batchAfterExpiry = composite.fetchLiveBuses(catalog)!!
        assertFalse(batchAfterExpiry.buses.containsKey("EAA-105"))
        assertTrue(batchAfterExpiry.buses.containsKey("058-U7"))

        val estAfterExpiry = composite.fetchEstimates()!!
        assertFalse(estAfterExpiry.containsKey(5001))
        assertTrue(estAfterExpiry.containsKey(213893))

        // 7. All sources fail -> throws
        ntThrowBus = true
        ntThrowEta = true
        try {
            composite.fetchLiveBuses(catalog)
            fail("Expected exception when all bus feeds fail")
        } catch (_: IllegalStateException) {
        }
        try {
            composite.fetchEstimates()
            fail("Expected exception when all estimate feeds fail")
        } catch (_: IllegalStateException) {
        }
    }

    @Test
    fun busUpstreamClient_parsesNewTaipeiGzippedPayloads() = runBlocking {
        fun gzipUtf8(text: String): ByteArray {
            val baos = ByteArrayOutputStream()
            GZIPOutputStream(baos).use { it.write(text.toByteArray(StandardCharsets.UTF_8)) }
            return baos.toByteArray()
        }

        val etaFetches = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val path = ex.requestURI.path
            when (path) {
                "/GetRoute.gz" -> {
                    val body = gzipUtf8(
                        """{"EssentialInfo":{"UpdateTime":"2026/12/11 11:01:27"},"BusInfo":[{"Id":16906,"providerName":"三峽區公所","nameZh":"F623","nameEn":"F623","pathAttributeId":158033,"pathAttributeName":"F623","departureZh":"三鶯國民運動中心","destinationZh":"福慶宮"}]}""",
                    )
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
                "/GetStop.gz" -> {
                    val body = gzipUtf8(
                        """{"BusInfo":[{"Id":213893,"routeId":16906,"nameZh":"四川橋","nameEn":"Sichuan Bridge","seqNo":0,"goBack":"0","longitude":"121.644816","latitude":"25.105065","address":"新北市汐止區","showLon":"121.644816","showLat":"25.105065"}]}""",
                    )
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
                "/GetBusShape.gz" -> {
                    val body = gzipUtf8(
                        """[{"UniRouteId":"0400000800","RouteID":16906,"SubRouteID":158033,"GoBack":0,"wkt":"LINESTRING (121.537477 24.958398, 121.539194 24.961960)"}]""",
                    )
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
                "/GetBusData.gz" -> {
                    val body = gzipUtf8(
                        """{"EssentialInfo":{"UpdateTime":"2026/12/11 11:32:00"},"BusInfo":[{"BusID":"058-U7","CarType":"5","DutyStatus":"1","BusStatus":"0","RouteID":"158033","GoBack":"","Longitude":"121.504192","Latitude":"25.004783","Speed":"24","Azimuth":"054","DataTime":"2026-12-11 11:30:33"}]}""",
                    )
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
                "/GetEstimateTime.gz" -> {
                    val count = etaFetches.incrementAndGet()
                    val ifNoneMatch = ex.requestHeaders.getFirst("If-None-Match")
                    if (count > 1 && ifNoneMatch == "\"nt-est-1\"") {
                        ex.sendResponseHeaders(304, -1)
                        ex.responseBody.close()
                    } else {
                        val body = gzipUtf8(
                            """{"BusInfo":[{"RouteID":16906,"StopID":213893,"EstimateTime":"831","GoBack":"1"}]}""",
                        )
                        ex.responseHeaders.add("ETag", "\"nt-est-1\"")
                        ex.sendResponseHeaders(200, body.size.toLong())
                        ex.responseBody.use { it.write(body) }
                    }
                }
                else -> {
                    ex.sendResponseHeaders(404, -1)
                    ex.responseBody.close()
                }
            }
        }
        server.start()
        val httpClient = OkHttpClient()
        try {
            val client = BusUpstreamClient(httpClient, baseUrl = "http://127.0.0.1:${server.address.port}")
            val catalog = client.fetchRoutes()
            assertEquals("F623", catalog.byId[16906]!!.name_zh)
            assertEquals(16906, catalog.pathAttrToMainId[158033])

            val stops = client.fetchStops()
            assertEquals("四川橋", stops[16906]!!.single().nameZh)

            val shapes = client.fetchShapes()
            assertEquals(16906, shapes.single().routeId)
            assertEquals(158033, shapes.single().subRouteId)

            val batch = client.fetchLiveBuses(catalog)!!
            val bus = batch.buses["058-U7"]!!
            assertEquals(16906, bus.main_route_id)
            assertEquals(158033, bus.path_attribute_id)
            assertEquals(2, bus.go_back) // empty GoBack defaults to 2
            assertEquals(540, bus.azimuth_x10) // "054" -> 54.0 deg -> 540
            assertEquals(5, bus.car_type)

            val estimates = client.fetchEstimates()!!
            assertEquals(831, estimates[213893]!!.single().estimate_seconds)
            // Conditional 304 honored on second fetch
            assertNull(client.fetchEstimates())
        } finally {
            server.stop(0)
            httpClient.dispatcher.executorService.shutdown()
            httpClient.connectionPool.evictAll()
        }
    }

    @Test
    fun busUpstreamClient_mergesBusSeatEventOccupancyAndStopPosition_andHandlesFallbackAnd304() =
        runBlocking {
            fun gzipUtf8(text: String): ByteArray {
                val baos = ByteArrayOutputStream()
                GZIPOutputStream(baos).use { it.write(text.toByteArray(StandardCharsets.UTF_8)) }
                return baos.toByteArray()
            }

            val busPhase = AtomicInteger(0)
            val seatPhase = AtomicInteger(0)
            val seatHits = AtomicInteger(0)
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/") { ex ->
                when (ex.requestURI.path) {
                    "/GetRoute.gz" -> {
                        val body = gzipUtf8(
                            """{"BusInfo":[{"Id":101,"nameZh":"307","pathAttributeId":1010,"pathAttributeName":"307"},{"Id":202,"nameZh":"262","pathAttributeId":2020,"pathAttributeName":"262"}]}""",
                        )
                        ex.sendResponseHeaders(200, body.size.toLong())
                        ex.responseBody.use { it.write(body) }
                    }

                    "/GetBusData.gz" -> {
                        val phase = busPhase.incrementAndGet()
                        val ifNoneMatch = ex.requestHeaders.getFirst("If-None-Match")
                        if (phase > 1 && ifNoneMatch == "\"bus-1\"") {
                            ex.sendResponseHeaders(304, -1)
                            ex.responseBody.close()
                        } else {
                            val body = gzipUtf8(
                                """{"EssentialInfo":{"UpdateTime":"2026/12/11 11:30:35"},"BusInfo":[""" +
                                        """{"BusID":"BUS-0","DutyStatus":"1","BusStatus":"0","RouteID":"1010","GoBack":"0","Longitude":"121.5175","Latitude":"25.0462","Speed":"20","Azimuth":"90","DataTime":"2026-12-11 11:30:33"},""" +
                                        """{"BusID":"BUS-1","DutyStatus":"1","BusStatus":"0","RouteID":"1010","GoBack":"0","Longitude":"121.5180","Latitude":"25.0462","Speed":"25","Azimuth":"90","DataTime":"2026-12-11 11:30:33"},""" +
                                        """{"BusID":"BUS-2","DutyStatus":"1","BusStatus":"0","RouteID":"1010","GoBack":"0","Longitude":"121.5185","Latitude":"25.0462","Speed":"10","Azimuth":"90","DataTime":"2026-12-11 11:30:33"},""" +
                                        """{"BusID":"BUS-NULL","DutyStatus":"1","BusStatus":"0","RouteID":"1010","GoBack":"0","Longitude":"121.5190","Latitude":"25.0462","Speed":"15","Azimuth":"90","DataTime":"2026-12-11 11:30:33"},""" +
                                        """{"BusID":"BUS-STALE","DutyStatus":"1","BusStatus":"0","RouteID":"1010","GoBack":"0","Longitude":"121.5195","Latitude":"25.0462","Speed":"18","Azimuth":"90","DataTime":"2026-12-11 11:30:33"},""" +
                                        """{"BusID":"BUS-WRONGROUTE","DutyStatus":"1","BusStatus":"0","RouteID":"1010","GoBack":"0","Longitude":"121.5200","Latitude":"25.0462","Speed":"12","Azimuth":"90","DataTime":"2026-12-11 11:30:33"}""" +
                                        """]}""",
                            )
                            ex.responseHeaders.add("ETag", "\"bus-1\"")
                            ex.sendResponseHeaders(200, body.size.toLong())
                            ex.responseBody.use { it.write(body) }
                        }
                    }

                    "/BusSeatEvent.gz" -> {
                        val phase = seatPhase.incrementAndGet()
                        val ifNoneMatch = ex.requestHeaders.getFirst("If-None-Match")
                        if (phase == 2 && ifNoneMatch == "\"seat-1\"") {
                            ex.sendResponseHeaders(304, -1)
                            ex.responseBody.close()
                        } else if (phase == 1) {
                            val body = gzipUtf8(
                                """{"BusInfo":[""" +
                                        """{"BusID":"BUS-0","RouteID":"1010","GoBack":"0","StopID":"5001","CarOnStop":"1","Level":0,"RemainingNum":0,"DataTime":"2026-12-11 11:30:30"},""" +
                                        """{"BusID":"BUS-1","RouteID":"1010","GoBack":"0","StopID":"5002","CarOnStop":"0","Level":1,"RemainingNum":35,"DataTime":"2026-12-11 11:30:30"},""" +
                                        """{"BusID":"BUS-2","RouteID":"1010","GoBack":"0","StopID":"5003","CarOnStop":"1","Level":2,"RemainingNum":null,"DataTime":"2026-12-11 11:30:30"},""" +
                                        """{"BusID":"BUS-NULL","RouteID":"1010","GoBack":"0","StopID":"5004","CarOnStop":"0","Level":null,"RemainingNum":null,"DataTime":"2026-12-11 11:30:30"},""" +
                                        """{"BusID":"BUS-STALE","RouteID":"1010","GoBack":"0","StopID":"5005","CarOnStop":"1","Level":2,"RemainingNum":50,"DataTime":"2026-12-11 11:10:00"},""" +
                                        """{"BusID":"BUS-WRONGROUTE","RouteID":"2020","GoBack":"0","StopID":"5006","CarOnStop":"1","Level":1,"RemainingNum":20,"DataTime":"2026-12-11 11:30:30"}""" +
                                        """]}""",
                            )
                            ex.responseHeaders.add("ETag", "\"seat-1\"")
                            ex.sendResponseHeaders(200, body.size.toLong())
                            ex.responseBody.use { it.write(body) }
                        } else {
                            val body = gzipUtf8(
                                """{"BusInfo":[""" +
                                        """{"BusID":"BUS-0","RouteID":"1010","GoBack":"0","StopID":"5009","CarOnStop":"0","Level":2,"RemainingNum":48,"DataTime":"2026-12-11 11:30:40"}""" +
                                        """]}""",
                            )
                            ex.responseHeaders.add("ETag", "\"seat-2\"")
                            ex.sendResponseHeaders(200, body.size.toLong())
                            ex.responseBody.use { it.write(body) }
                        }
                    }

                    else -> {
                        ex.sendResponseHeaders(404, -1)
                        ex.responseBody.close()
                    }
                }
            }
            server.start()

            val fallbackSeatHits = AtomicInteger(0)
            val fallbackEventHits = AtomicInteger(0)
            val fallbackServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            fallbackServer.createContext("/") { ex ->
                when (ex.requestURI.path) {
                    "/GetRoute.gz" -> {
                        val body = gzipUtf8(
                            """{"BusInfo":[{"Id":101,"nameZh":"307","pathAttributeId":1010,"pathAttributeName":"307"}]}""",
                        )
                        ex.sendResponseHeaders(200, body.size.toLong())
                        ex.responseBody.use { it.write(body) }
                    }

                    "/GetBusData.gz" -> {
                        val body = gzipUtf8(
                            """{"EssentialInfo":{"UpdateTime":"2026/12/11 11:30:35"},"BusInfo":[{"BusID":"FB-1","DutyStatus":"1","BusStatus":"0","RouteID":"1010","GoBack":"0","Longitude":"121.5175","Latitude":"25.0462","Speed":"20","Azimuth":"90","DataTime":"2026-12-11 11:30:33"}]}""",
                        )
                        ex.sendResponseHeaders(200, body.size.toLong())
                        ex.responseBody.use { it.write(body) }
                    }

                    "/BusSeatEvent.gz" -> {
                        fallbackSeatHits.incrementAndGet()
                        ex.sendResponseHeaders(404, -1)
                        ex.responseBody.close()
                    }

                    "/GetBusEvent.gz" -> {
                        fallbackEventHits.incrementAndGet()
                        val body = gzipUtf8(
                            """{"BusInfo":[{"BusID":"FB-1","RouteID":"1010","GoBack":"0","StopID":"7777","CarOnStop":"1","DataTime":"2026-12-11 11:30:30"}]}""",
                        )
                        ex.sendResponseHeaders(200, body.size.toLong())
                        ex.responseBody.use { it.write(body) }
                    }

                    else -> {
                        ex.sendResponseHeaders(404, -1)
                        ex.responseBody.close()
                    }
                }
            }
            fallbackServer.start()

            val httpClient = OkHttpClient()
            try {
                val client = BusUpstreamClient(
                    httpClient,
                    baseUrl = "http://127.0.0.1:${server.address.port}"
                )
                val catalog = client.fetchRoutes()

                val firstBatch = client.fetchLiveBuses(catalog)!!
                val b0 = firstBatch.buses["BUS-0"]!!
                assertEquals(5001, b0.stop_id)
                assertEquals(2, b0.car_on_stop)
                assertEquals(1, b0.occupancy_level)
                assertEquals(1, b0.passenger_count_plus_one)

                val b1 = firstBatch.buses["BUS-1"]!!
                assertEquals(5002, b1.stop_id)
                assertEquals(1, b1.car_on_stop)
                assertEquals(2, b1.occupancy_level)
                assertEquals(36, b1.passenger_count_plus_one)

                val b2 = firstBatch.buses["BUS-2"]!!
                assertEquals(5003, b2.stop_id)
                assertEquals(2, b2.car_on_stop)
                assertEquals(3, b2.occupancy_level)
                assertEquals(0, b2.passenger_count_plus_one)

                val bNull = firstBatch.buses["BUS-NULL"]!!
                assertEquals(5004, bNull.stop_id)
                assertEquals(1, bNull.car_on_stop)
                assertEquals(0, bNull.occupancy_level)
                assertEquals(0, bNull.passenger_count_plus_one)

                val bStale = firstBatch.buses["BUS-STALE"]!!
                assertEquals(0, bStale.stop_id)
                assertEquals(0, bStale.occupancy_level)

                val bWrong = firstBatch.buses["BUS-WRONGROUTE"]!!
                assertEquals(0, bWrong.stop_id)
                assertEquals(0, bWrong.occupancy_level)

                // Dual 304 -> null
                assertNull(client.fetchLiveBuses(catalog))

                // Bus 304 + event updated -> emits merged batch with updated BUS-0
                val eventOnlyUpdate = client.fetchLiveBuses(catalog)!!
                val updatedB0 = eventOnlyUpdate.buses["BUS-0"]!!
                assertEquals(5009, updatedB0.stop_id)
                assertEquals(1, updatedB0.car_on_stop)
                assertEquals(3, updatedB0.occupancy_level)
                assertEquals(49, updatedB0.passenger_count_plus_one)
                assertEquals(0, seatHits.get())

                // 404 fallback from BusSeatEvent.gz -> GetBusEvent.gz is remembered
                val fbClient = BusUpstreamClient(
                    httpClient,
                    baseUrl = "http://127.0.0.1:${fallbackServer.address.port}"
                )
                val fbCatalog = fbClient.fetchRoutes()
                val fbBatch1 = fbClient.fetchLiveBuses(fbCatalog)!!
                val fbBus1 = fbBatch1.buses["FB-1"]!!
                assertEquals(7777, fbBus1.stop_id)
                assertEquals(2, fbBus1.car_on_stop)
                assertEquals(0, fbBus1.occupancy_level)
                assertEquals(1, fallbackSeatHits.get())
                assertEquals(1, fallbackEventHits.get())

                fbClient.fetchLiveBuses(fbCatalog)
                assertEquals(1, fallbackSeatHits.get())
                assertEquals(2, fallbackEventHits.get())
            } finally {
                server.stop(0)
                fallbackServer.stop(0)
                httpClient.dispatcher.executorService.shutdown()
                httpClient.connectionPool.evictAll()
            }
        }

    @Test
    fun compositeBusUpstreamSource_pickFresherBusPreservesEventAndOccupancyMetadata() {
        val baseTime = 1_760_000_000_000L
        val taipei = BusRecord(
            bus_id = "EAA-105",
            main_route_id = 101,
            path_attribute_id = 1010,
            go_back = 0,
            lat_e6 = CoordPacker.toE6(25.0462),
            lon_e6 = CoordPacker.toE6(121.5175),
            speed = 20,
            data_time_epoch_ms = baseTime,
            stop_id = 5001,
            car_on_stop = 2,
            occupancy_level = 1,
            passenger_count_plus_one = 10,
        )
        val ntpcSlightlyNewer = BusRecord(
            bus_id = "EAA-105",
            main_route_id = 101,
            path_attribute_id = 1010,
            go_back = 0,
            lat_e6 = CoordPacker.toE6(25.0470),
            lon_e6 = CoordPacker.toE6(121.5180),
            speed = 32,
            data_time_epoch_ms = baseTime + 30_000L,
        )

        val merged = CompositeBusUpstreamSource.pickFresherBus(taipei, ntpcSlightlyNewer)
        assertEquals(32, merged.speed)
        assertEquals(baseTime + 30_000L, merged.data_time_epoch_ms)
        assertEquals(5001, merged.stop_id)
        assertEquals(2, merged.car_on_stop)
        assertEquals(1, merged.occupancy_level)
        assertEquals(10, merged.passenger_count_plus_one)

        val ntpcMuchNewer = ntpcSlightlyNewer.copy(data_time_epoch_ms = baseTime + 180_000L)
        val unmerged = CompositeBusUpstreamSource.pickFresherBus(taipei, ntpcMuchNewer)
        assertEquals(0, unmerged.stop_id)
        assertEquals(0, unmerged.occupancy_level)
        assertEquals(0, unmerged.passenger_count_plus_one)
    }

    @Test
    fun liveStreamSession_emitsDeltaWhenOnlyOccupancyOrStopChanges() {
        val session = LiveStreamSession()
        session.updateFilter(
            SubscribeFilter(
                bbox = BBox(
                    min_lat_e6 = CoordPacker.toE6(25.00),
                    min_lon_e6 = CoordPacker.toE6(121.45),
                    max_lat_e6 = CoordPacker.toE6(25.10),
                    max_lon_e6 = CoordPacker.toE6(121.60),
                ),
                zoom_level = 14f,
                enable_buses = true,
                include_all_buses = true,
            ),
        )

        val initialBus = BusRecord(
            bus_id = "EAA-105",
            main_route_id = 101,
            path_attribute_id = 1010,
            go_back = 0,
            lat_e6 = CoordPacker.toE6(25.0462),
            lon_e6 = CoordPacker.toE6(121.5175),
            speed = 25,
            data_time_epoch_ms = 1_760_000_000_000L,
            stop_id = 5001,
            car_on_stop = 2,
            occupancy_level = 1,
            passenger_count_plus_one = 8,
        )
        val snap1 = session.computeNextMessage(
            LiveStateSnapshot(
                revision = 1L,
                buses = mapOf("EAA-105" to initialBus),
            ),
        )
        assertNotNull(snap1?.snapshot)

        val updatedBus = initialBus.copy(
            stop_id = 5002,
            occupancy_level = 3,
        )
        val deltaMsg = session.computeNextMessage(
            LiveStateSnapshot(
                revision = 2L,
                buses = mapOf("EAA-105" to updatedBus),
            ),
        )
        val delta = deltaMsg?.delta
        assertNotNull(delta)
        assertEquals(1, delta!!.bus_upserts.size)
        assertEquals(5002, delta.bus_upserts[0].stop_id)
        assertEquals(3, delta.bus_upserts[0].occupancy_level)
    }

    @Test
    fun httpAndWebSocketRoutes_serveTaipeiAndNewTaipeiCompositeData() = testApplication {
        val tpUpstream = FakeBusUpstream()
        val ntRoute = RouteMetaRecord(
            id = 16906,
            path_attribute_id = 158033,
            name_zh = "F623",
            name_en = "F623",
            path_attribute_name = "F623",
            departure_zh = "三鶯國民運動中心",
            destination_zh = "福慶宮",
            provider_name = "三峽區公所",
        )
        val ntUpstream = ConfigurableFakeBusUpstream(
            routeCatalog = RouteCatalogData(
                byId = mapOf(16906 to ntRoute),
                pathAttrToMainId = mapOf(158033 to 16906, 16906 to 16906),
            ),
            stops = mapOf(
                16906 to listOf(
                    RawBusStop(
                        id = 213893,
                        routeId = 16906,
                        nameZh = "中和國中",
                        nameEn = "Zhonghe Junior High",
                        seqNo = 1,
                        goBack = 0,
                        longitude = 121.5042,
                        latitude = 25.0048,
                        address = "新北市中和區",
                    ),
                ),
            ),
            shapes = listOf(
                RawBusShape(
                    routeId = 16906,
                    subRouteId = 158033,
                    goBack = 0,
                    wkt = "LINESTRING (121.5042 25.0048, 121.4900 24.9950)",
                ),
            ),
            liveBusProvider = {
                LiveBusBatch(
                    updateTime = "2026-12-11 11:32:00",
                    buses = mapOf(
                        "058-U7" to BusRecord(
                            bus_id = "058-U7",
                            main_route_id = 16906,
                            path_attribute_id = 158033,
                            go_back = 0,
                            lat_e6 = CoordPacker.toE6(25.0048),
                            lon_e6 = CoordPacker.toE6(121.5042),
                            speed = 24,
                            azimuth_x10 = 540,
                            car_type = 1,
                            duty_status = 1,
                            bus_status = 0,
                            data_time_epoch_ms = 1_760_000_005_000L,
                        ),
                    ),
                )
            },
            estimateProvider = {
                mapOf(
                    213893 to listOf(
                        EstimateRecord(stop_id = 213893, route_id = 16906, estimate_seconds = 180, go_back = 0),
                    ),
                )
            },
        )
        val composite = CompositeBusUpstreamSource(
            sources = listOf(
                NamedBusSource("taipei", tpUpstream),
                NamedBusSource("newtaipei", ntUpstream),
            ),
        )

        application {
            taipeiBusBackendModule(
                busUpstream = composite,
                youBikeUpstream = FakeYouBikeUpstream(),
                config = BackendConfig(
                    busPollIntervalMs = 200L,
                    etaPollIntervalMs = 200L,
                    youBikePollIntervalMs = 200L,
                    idleGraceMs = 500L,
                ),
            )
        }

        val bundle = StaticBundle.ADAPTER.decode(client.get("/v1/static/bundle").bodyAsBytes())
        assertEquals(setOf("307", "F623"), bundle.routes.map { it.name_zh }.toSet())

        val ntShapeResp = client.get("/v1/routes/16906/shape")
        assertEquals(HttpStatusCode.OK, ntShapeResp.status)
        assertEquals(16906, RouteShapeResponse.ADAPTER.decode(ntShapeResp.bodyAsBytes()).route_id)

        val searchResp = client.get("/v1/search/buses?q=f623&allowRoute=1")
        assertEquals(HttpStatusCode.OK, searchResp.status)
        val searchProto = BusSearchResponse.ADAPTER.decode(searchResp.bodyAsBytes())
        assertEquals(listOf("058-U7"), searchProto.buses.map { it.bus_id })

        val wsClient = createClient { install(ClientWebSockets) }
        wsClient.webSocket("/v1/live") {
            val sub = ClientMessage(
                subscribe = SubscribeFilter(
                    bbox = BBox(
                        min_lat_e6 = CoordPacker.toE6(24.98),
                        min_lon_e6 = CoordPacker.toE6(121.45),
                        max_lat_e6 = CoordPacker.toE6(25.03),
                        max_lon_e6 = CoordPacker.toE6(121.52),
                    ),
                    zoom_level = 14.0f,
                    watch_stop_ids = listOf(213893),
                    watch_eta_route_id = 16906,
                    enable_buses = true,
                    include_all_buses = true,
                    enable_youbike = false,
                ),
            )
            send(Frame.Binary(true, ClientMessage.ADAPTER.encode(sub)))

            var sawNtBus = false
            var sawNtEta = false
            kotlinx.coroutines.withTimeout(5_000L) {
                while (!sawNtBus || !sawNtEta) {
                    val frame = incoming.receive() as Frame.Binary
                    val msg = ServerMessage.ADAPTER.decode(frame.readBytes())
                    msg.snapshot?.let { snap ->
                        if (snap.buses.any { it.bus_id == "058-U7" }) sawNtBus = true
                        if (snap.estimates.any { it.stop_id == 213893 && it.estimate_seconds == 180 }) sawNtEta = true
                    }
                    msg.delta?.let { delta ->
                        if (delta.bus_upserts.any { it.bus_id == "058-U7" }) sawNtBus = true
                        if (delta.estimate_upserts.any { it.stop_id == 213893 && it.estimate_seconds == 180 }) sawNtEta = true
                    }
                }
            }
            assertTrue(sawNtBus)
            assertTrue(sawNtEta)
        }
    }

    @Test
    fun searchBuses_matchesTaipeiTrunkRouteOldNumberAlias() = testApplication {
        val renaiMeta = RouteMetaRecord(
            id = 10932,
            path_attribute_id = 109320,
            name_zh = "仁愛幹線",
            name_en = "Renai Metro Bus",
            path_attribute_name = "仁愛幹線",
            departure_zh = "五福新村",
            destination_zh = "南港花園社區",
            provider_name = "臺北客運",
        )
        val upstream = ConfigurableFakeBusUpstream(
            routeCatalog = RouteCatalogData(
                byId = mapOf(10932 to renaiMeta),
                pathAttrToMainId = mapOf(109320 to 10932, 10932 to 10932),
            ),
            stops = mapOf(
                10932 to listOf(
                    RawBusStop(
                        id = 9001,
                        routeId = 10932,
                        nameZh = "仁愛國中",
                        nameEn = "Renai Jr. High",
                        seqNo = 1,
                        goBack = 0,
                        longitude = 121.55,
                        latitude = 25.037,
                        address = "臺北市大安區",
                    ),
                ),
            ),
            shapes = listOf(
                RawBusShape(
                    routeId = 10932,
                    subRouteId = 109320,
                    goBack = 0,
                    wkt = "LINESTRING (121.55 25.037, 121.56 25.038)",
                ),
            ),
            liveBusProvider = {
                LiveBusBatch(
                    updateTime = "2026-12-11 11:30:35",
                    buses = mapOf(
                        "RENAI-1" to BusRecord(
                            bus_id = "RENAI-1",
                            main_route_id = 10932,
                            path_attribute_id = 109320,
                            go_back = 0,
                            lat_e6 = CoordPacker.toE6(25.037),
                            lon_e6 = CoordPacker.toE6(121.55),
                            speed = 22,
                            data_time_epoch_ms = 1_760_000_000_000L,
                        ),
                    ),
                )
            },
            estimateProvider = { emptyMap() },
        )
        application {
            taipeiBusBackendModule(
                busUpstream = upstream,
                youBikeUpstream = FakeYouBikeUpstream(),
                config = BackendConfig(
                    busPollIntervalMs = 200L,
                    etaPollIntervalMs = 200L,
                    youBikePollIntervalMs = 200L,
                ),
            )
        }

        val resp = client.get("/v1/search/buses?q=263&allowRoute=true")
        assertEquals(HttpStatusCode.OK, resp.status)
        val proto = BusSearchResponse.ADAPTER.decode(resp.bodyAsBytes())
        assertEquals(listOf("RENAI-1"), proto.buses.map { it.bus_id })
    }

    @Test
    fun osmRoadRouteGenerator_decodesPolyline6AndChunksWithOverlap() {
        // Valhalla polyline6 encoding for [(25.046250, 121.517530), (25.047250, 121.518530)]
        val encoded = "smuwn@s|ywfFo}@o}@"
        val decoded = OsmRoadRouteGenerator.decodePolyline6(encoded)
        assertEquals(2, decoded.size)
        assertEquals(25.046250, decoded[0].lat, 1e-6)
        assertEquals(121.517530, decoded[0].lon, 1e-6)
        assertEquals(25.047250, decoded[1].lat, 1e-6)
        assertEquals(121.518530, decoded[1].lon, 1e-6)

        val stops = (1..50).map { i ->
            RawBusStop(
                id = i,
                routeId = 19178,
                nameZh = "站$i",
                nameEn = "Stop $i",
                seqNo = i,
                goBack = 0,
                longitude = 121.5 + i * 0.001,
                latitude = 25.0 + i * 0.001,
                address = "",
            )
        }
        val chunks = OsmRoadRouteGenerator.chunkStopsWithOverlap(stops, maxChunkSize = 25)
        assertEquals(3, chunks.size)
        assertEquals(25, chunks[0].size)
        assertEquals(chunks[0].last().id, chunks[1].first().id)
        assertEquals(chunks[1].last().id, chunks[2].first().id)
        assertEquals(50, chunks.last().last().id)
    }

    @Test
    fun staticDataStore_generatesMissingRouteAndKeepsCanonicalEtag() = runBlocking {
        val meta260 = RouteMetaRecord(
            id = 19178,
            path_attribute_id = 161498,
            name_zh = "260區預",
            name_en = "260 Shuttle Reserve",
            path_attribute_name = "260區預",
            departure_zh = "陽明山",
            destination_zh = "臺北車站",
            provider_name = "大都會客運",
        )
        val stops = mapOf(
            19178 to listOf(
                RawBusStop(1, 19178, "陽明山總站", "", 1, 0, 121.54603, 25.15148, ""),
                RawBusStop(2, 19178, "臺北車站", "", 2, 0, 121.51753, 25.04625, ""),
            ),
        )
        val upstream = ConfigurableFakeBusUpstream(
            routeCatalog = RouteCatalogData(
                byId = mapOf(19178 to meta260),
                pathAttrToMainId = mapOf(161498 to 19178, 19178 to 19178),
            ),
            stops = stops,
            shapes = emptyList(),
            liveBusProvider = { null },
            estimateProvider = { emptyMap() },
        )
        val generatedLine = CoordPacker.encodePolyline(
            listOf(25.15148 to 121.54603, 25.10000 to 121.53000, 25.04625 to 121.51753),
        )
        var genCalls = 0
        val fakeGen = object : RoutePathGenerator {
            override suspend fun generateRouteShape(
                routeId: Int,
                stopsByDirection: Map<Int, List<RawBusStop>>,
            ): List<SubRouteShape> {
                genCalls++
                return listOf(
                    SubRouteShape(
                        sub_route_id = 0,
                        go_back = 0,
                        polylines = listOf(generatedLine)
                    )
                )
            }
        }
        val clockMs = AtomicLong(1_000_000L)
        val store = StaticDataStore(
            upstream = upstream,
            ttlMillis = 100L,
            clock = clockMs::get,
            routePathGenerator = fakeGen,
        )

        val bundle1 = store.getStaticBundle()
        val shape1 = store.getRouteShape(19178)
        assertNotNull(shape1)
        assertEquals(1, genCalls)
        val decodedShape = RouteShapeResponse.ADAPTER.decode(shape1!!.bytes)
        assertEquals(1, decodedShape.shapes.size)
        val allShapes = store.getAllRouteShapes()
        val batch = BatchRouteShapesResponse.ADAPTER.decode(allShapes.bytes)
        assertEquals(1, batch.routes.size)

        // Advance past TTL with identical upstream data -> canonical ETag stays identical
        clockMs.addAndGet(500L)
        val bundle2 = store.getStaticBundle()
        assertEquals(bundle1.etag, bundle2.etag)
        val manifest = store.getStaticManifest("\"yb-etag\"")
        assertEquals(bundle1.etag, manifest.bundle_etag)
        assertEquals(allShapes.etag, manifest.shapes_etag)
        assertEquals("\"yb-etag\"", manifest.youbike_etag)
    }

    @Test
    fun sqliteStoreAndArrivalTracker_dedupesDwellSupportsGpsFallbackAndPrunes() {
        BackendSqliteStore.openInMemory().use { db ->
            val nowMs = 1_767_200_000_000L
            val routeMeta = RouteMetaRecord(id = 101, path_attribute_id = 1010, name_zh = "307")
            val catalog = RouteCatalogData(
                byId = mapOf(101 to routeMeta),
                pathAttrToMainId = mapOf(101 to 101, 1010 to 101),
            )
            val stopA = RawBusStop(5001, 101, "臺北車站", "", 1, 0, 121.51753, 25.04625, "")
            val stopB = RawBusStop(5002, 101, "中華路北站", "", 2, 0, 121.50900, 25.04400, "")
            val stopsById = mapOf(5001 to stopA, 5002 to stopB)
            val stopsByRouteDir = mapOf((101 to 0) to listOf(stopA, stopB))

            val clockMs = AtomicLong(nowMs)
            val tracker = BusArrivalTracker(db, retentionDays = 7, clock = clockMs::get)

            // 1. Official CarOnStop == 1 (encoded as 2) at stopA
            val atStopA = BusRecord(
                bus_id = "EAA-105",
                main_route_id = 101,
                go_back = 0,
                lat_e6 = CoordPacker.toE6(25.04625),
                lon_e6 = CoordPacker.toE6(121.51753),
                stop_id = 5001,
                car_on_stop = 2,
                data_time_epoch_ms = nowMs,
                occupancy_level = 2,
            )
            assertEquals(
                1,
                tracker.onBusBatch(mapOf("EAA-105" to atStopA), catalog, stopsById, stopsByRouteDir)
            )
            // Dwelling at same stop -> deduplicated (0 new rows)
            clockMs.addAndGet(5_000L)
            assertEquals(
                0,
                tracker.onBusBatch(
                    mapOf("EAA-105" to atStopA.copy(data_time_epoch_ms = nowMs + 5_000L)),
                    catalog,
                    stopsById,
                    stopsByRouteDir
                )
            )
            // Departed stopA
            assertEquals(
                0,
                tracker.onBusBatch(
                    mapOf(
                        "EAA-105" to atStopA.copy(
                            car_on_stop = 1,
                            data_time_epoch_ms = nowMs + 10_000L
                        )
                    ), catalog, stopsById, stopsByRouteDir
                )
            )
            // Re-entering stopA within 3-minute cooldown -> deduplicated
            assertEquals(
                0,
                tracker.onBusBatch(
                    mapOf("EAA-105" to atStopA.copy(data_time_epoch_ms = nowMs + 60_000L)),
                    catalog,
                    stopsById,
                    stopsByRouteDir
                )
            )

            // 2. GPS proximity fallback (stop_id == 0) arriving at stopB
            val gpsAtB = BusRecord(
                bus_id = "EAA-105",
                main_route_id = 101,
                go_back = 0,
                lat_e6 = CoordPacker.toE6(25.04405),
                lon_e6 = CoordPacker.toE6(121.50902),
                stop_id = 0,
                data_time_epoch_ms = nowMs + 300_000L,
            )
            assertEquals(
                1,
                tracker.onBusBatch(mapOf("EAA-105" to gpsAtB), catalog, stopsById, stopsByRouteDir)
            )

            // 3. GPS fallback when stop_id > 0 but car_on_stop == 0 (unspecified)
            val unspecifiedAtA = BusRecord(
                bus_id = "EAA-106",
                main_route_id = 101,
                go_back = 0,
                lat_e6 = CoordPacker.toE6(25.04625),
                lon_e6 = CoordPacker.toE6(121.51753),
                stop_id = 5001,
                car_on_stop = 0,
                data_time_epoch_ms = nowMs + 360_000L,
            )
            assertEquals(
                1,
                tracker.onBusBatch(
                    mapOf("EAA-106" to unspecifiedAtA),
                    catalog,
                    stopsById,
                    stopsByRouteDir,
                ),
            )

            // Query by normalized plate + pagination
            val (busEvents, hasMoreBus) = db.queryBusArrivals(
                "eaa105",
                nowMs - 1000,
                nowMs + 600_000L,
                null,
                null,
                1
            )
            assertEquals(1, busEvents.size)
            assertTrue(hasMoreBus)
            assertEquals(5002, busEvents[0].stop_id)

            val (page2, hasMore2) = db.queryBusArrivals(
                "eaa105",
                nowMs - 1000,
                nowMs + 600_000L,
                busEvents[0].arrived_at_ms,
                null,
                10
            )
            assertEquals(1, page2.size)
            assertFalse(hasMore2)
            assertEquals(5001, page2[0].stop_id)

            // Query by station stopIds
            val (stEvents, _) = db.queryStationArrivals(
                null,
                listOf(5001),
                null,
                null,
                nowMs - 1000,
                nowMs + 600_000L,
                null,
                10
            )
            assertEquals(2, stEvents.size)
            assertTrue(stEvents.any { it.bus_id == "EAA-105" })
            assertTrue(stEvents.any { it.bus_id == "EAA-106" })

            // Query by stopName with 台/臺 variant matching
            val (variantEvents, _) = db.queryStationArrivals(
                "台北車站",
                emptyList(),
                null,
                null,
                nowMs - 1000,
                nowMs + 600_000L,
                null,
                10
            )
            assertEquals(2, variantEvents.size)

            // Suggestions
            val suggestions = db.suggestBuses("EAA", nowMs - 1000, 10)
            assertEquals(2, suggestions.size)
            assertEquals(2, suggestions.first { it.bus_id == "EAA-105" }.arrival_count)

            // Generated shape cache round-trip
            db.putGeneratedRouteShape(19178, "hash-a", byteArrayOf(1, 2, 3), nowMs)
            assertTrue(
                db.getGeneratedRouteShape(19178, "hash-a")!!.contentEquals(byteArrayOf(1, 2, 3))
            )
            assertNull(db.getGeneratedRouteShape(19178, "hash-b"))

            // Pruning old records at 70-day (10-week) boundary and keeping summary table consistent
            db.insertArrivalsBatch(
                listOf(
                    BusArrivalEventRecord(
                        bus_id = "KEPT-69",
                        route_id = 101,
                        route_name = "307",
                        go_back = 0,
                        stop_id = 5001,
                        stop_name = "臺北車站",
                        arrived_at_ms = nowMs - 69L * 86_400_000L,
                    ),
                    BusArrivalEventRecord(
                        bus_id = "OLD-71",
                        route_id = 101,
                        route_name = "307",
                        go_back = 0,
                        stop_id = 5001,
                        stop_name = "臺北車站",
                        arrived_at_ms = nowMs - 71L * 86_400_000L,
                    ),
                    BusArrivalEventRecord(
                        bus_id = "EAA-105",
                        route_id = 101,
                        route_name = "307",
                        go_back = 0,
                        stop_id = 5001,
                        stop_name = "臺北車站",
                        arrived_at_ms = nowMs - 72L * 86_400_000L,
                    ),
                ),
            )
            assertEquals(6L, db.totalArrivalRowCount())
            assertEquals(3,
                db.suggestBuses("EAA", nowMs - 80L * 86_400_000L, 10)
                    .first { it.bus_id == "EAA-105" }.arrival_count
            )
            val deleted = db.pruneArrivalsBefore(nowMs - 70L * 86_400_000L)
            assertEquals(2, deleted)
            assertEquals(4L, db.totalArrivalRowCount())
            val postPruneSuggestions = db.suggestBuses("", nowMs - 70L * 86_400_000L, 10)
            assertEquals(2, postPruneSuggestions.first { it.bus_id == "EAA-105" }.arrival_count)
            assertTrue(postPruneSuggestions.any { it.bus_id == "KEPT-69" })
            assertFalse(postPruneSuggestions.any { it.bus_id == "OLD-71" })
        }
    }

    @Test
    fun staticManifestShapesAndHistoryEndpoints_workOverHttp() = testApplication {
        val db = BackendSqliteStore.openInMemory()
        val nowMs = 1_767_200_000_000L
        db.insertArrivalsBatch(
            listOf(
                BusArrivalEventRecord(
                    bus_id = "EAA-200",
                    route_id = 101,
                    route_name = "307",
                    go_back = 0,
                    stop_id = 5001,
                    stop_name = "臺北車站",
                    arrived_at_ms = nowMs - 60_000L,
                ),
            ),
        )
        val upstream = ConfigurableFakeBusUpstream(
            routeCatalog = RouteCatalogData(
                byId = mapOf(
                    101 to RouteMetaRecord(
                        id = 101,
                        path_attribute_id = 1010,
                        name_zh = "307"
                    )
                ),
                pathAttrToMainId = mapOf(101 to 101, 1010 to 101),
            ),
            stops = mapOf(
                101 to listOf(
                    RawBusStop(
                        5001,
                        101,
                        "臺北車站",
                        "",
                        1,
                        0,
                        121.5175,
                        25.0462,
                        ""
                    )
                )
            ),
            shapes = listOf(RawBusShape(101, 1010, 0, "LINESTRING (121.51 25.04, 121.52 25.05)")),
            liveBusProvider = { null },
            estimateProvider = { emptyMap() },
        )
        application {
            taipeiBusBackendModule(
                busUpstream = upstream,
                youBikeUpstream = FakeYouBikeUpstream(),
                config = BackendConfig(
                    busPollIntervalMs = 200L,
                    etaPollIntervalMs = 200L,
                    youBikePollIntervalMs = 200L,
                    continuousBusPolling = false,
                ),
                clock = { nowMs },
                sqliteStore = db,
                closeSqliteOnStop = true,
            )
        }

        val manifestResp = client.get("/v1/static/manifest")
        assertEquals(HttpStatusCode.OK, manifestResp.status)
        val manifest = StaticManifest.ADAPTER.decode(manifestResp.bodyAsBytes())
        assertTrue(manifest.bundle_etag.isNotBlank())
        assertTrue(manifest.shapes_etag.isNotBlank())

        val shapesResp = client.get("/v1/static/shapes")
        assertEquals(HttpStatusCode.OK, shapesResp.status)
        assertEquals(manifest.shapes_etag, shapesResp.headers[HttpHeaders.ETag])
        val shapes304 = client.get("/v1/static/shapes") {
            header(HttpHeaders.IfNoneMatch, manifest.shapes_etag)
        }
        assertEquals(HttpStatusCode.NotModified, shapes304.status)

        val busHistResp = client.get("/v1/history/bus?busId=eaa200")
        assertEquals(HttpStatusCode.OK, busHistResp.status)
        val busHist = ArrivalHistoryResponse.ADAPTER.decode(busHistResp.bodyAsBytes())
        assertEquals(1, busHist.events.size)
        assertEquals("臺北車站", busHist.events[0].stop_name)

        val stHistResp = client.get("/v1/history/station?stopIds=5001")
        assertEquals(HttpStatusCode.OK, stHistResp.status)
        val stHist = ArrivalHistoryResponse.ADAPTER.decode(stHistResp.bodyAsBytes())
        assertEquals(1, stHist.events.size)
        assertEquals("EAA-200", stHist.events[0].bus_id)

        val healthResp = client.get("/healthz")
        assertEquals(HttpStatusCode.OK, healthResp.status)
        assertTrue(healthResp.bodyAsText().contains("\"sqliteReady\": true"))

        val suggestResp = client.get("/v1/history/buses/suggest?q=200")
        assertEquals(HttpStatusCode.OK, suggestResp.status)
        val suggestions = ArrivalBusSuggestionsResponse.ADAPTER.decode(suggestResp.bodyAsBytes())
        assertEquals(listOf("EAA-200"), suggestions.buses.map { it.bus_id })
    }
}

private class ConfigurableFakeBusUpstream(
    private val routeCatalog: RouteCatalogData,
    private val stops: Map<Int, List<RawBusStop>>,
    private val shapes: List<RawBusShape>,
    var liveBusProvider: (RouteCatalogData) -> LiveBusBatch?,
    var estimateProvider: () -> Map<Int, List<EstimateRecord>>?,
) : BusUpstreamSource {
    override suspend fun fetchRoutes(): RouteCatalogData = routeCatalog
    override suspend fun fetchStops(): Map<Int, List<RawBusStop>> = stops
    override suspend fun fetchShapes(): List<RawBusShape> = shapes
    override suspend fun fetchLiveBuses(routeCatalog: RouteCatalogData): LiveBusBatch? = liveBusProvider(routeCatalog)
    override suspend fun fetchEstimates(): Map<Int, List<EstimateRecord>>? = estimateProvider()
}
