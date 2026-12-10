package com.example.taipeibus.backend

import com.example.taipeibus.backend.state.DemandDrivenPoller
import com.example.taipeibus.backend.state.LiveStateStore
import com.example.taipeibus.backend.state.PollerConfig
import com.example.taipeibus.backend.state.StaticDataStore
import com.example.taipeibus.backend.upstream.BusUpstreamSource
import com.example.taipeibus.backend.upstream.LatLon
import com.example.taipeibus.backend.upstream.LiveBusBatch
import com.example.taipeibus.backend.upstream.RawBusShape
import com.example.taipeibus.backend.upstream.RawBusStop
import com.example.taipeibus.backend.upstream.RouteCatalogData
import com.example.taipeibus.backend.upstream.WktSimplifier
import com.example.taipeibus.backend.upstream.YouBikeUpstreamClient
import com.example.taipeibus.backend.upstream.YouBikeUpstreamSource
import com.example.taipeibus.backend.ws.LiveStreamSession
import com.example.taipeibus.proto.v1.BBox
import com.example.taipeibus.proto.v1.BatchRouteShapesResponse
import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.BusSearchResponse
import com.example.taipeibus.proto.v1.ClientMessage
import com.example.taipeibus.proto.v1.EstimateRecord
import com.example.taipeibus.proto.v1.RouteMetaRecord
import com.example.taipeibus.proto.v1.RouteShapeResponse
import com.example.taipeibus.proto.v1.ServerMessage
import com.example.taipeibus.proto.v1.StaticBundle
import com.example.taipeibus.proto.v1.SubscribeFilter
import com.example.taipeibus.proto.v1.YouBikeRecord
import com.example.taipeibus.proto.v1.YouBikeStaticCatalog
import com.example.taipeibus.shared.CoordPacker
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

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
    fun youBikeUpstreamClient_filtersStrictlyTaipeiAndNewTaipei() {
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
              }
            ]
        """.trimIndent()

        val parsed = YouBikeUpstreamClient.parseStationsFromJsonString(sampleJson)
        assertEquals(2, parsed.size)
        assertTrue(parsed.containsKey("500101001"))
        assertTrue(parsed.containsKey("500201005"))
        assertEquals("捷運科技大樓站", parsed["500101001"]!!.name_tw)
        assertEquals(0, parsed["500101001"]!!.area_code_num)
        assertEquals(5, parsed["500201005"]!!.area_code_num)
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
}
