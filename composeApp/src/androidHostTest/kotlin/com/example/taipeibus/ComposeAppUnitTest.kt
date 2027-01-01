package com.example.taipeibus

import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusOccupancyLevel
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.BusStop
import com.example.taipeibus.data.BusStopPresence
import com.example.taipeibus.data.BusStopSearchResult
import com.example.taipeibus.data.EtaStatusCategory
import com.example.taipeibus.data.FavoriteGroup
import com.example.taipeibus.data.FavoriteGroupsCodec
import com.example.taipeibus.data.FavoriteItem
import com.example.taipeibus.data.FavoriteItemType
import com.example.taipeibus.data.LiveStreamAccumulator
import com.example.taipeibus.data.MapBusStopCluster
import com.example.taipeibus.data.PassingStopCandidate
import com.example.taipeibus.data.ProtoMappers
import com.example.taipeibus.data.RouteActiveCountInfo
import com.example.taipeibus.data.SearchFilterTab
import com.example.taipeibus.data.SelectedStopGroupOverlay
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.data.StopLocationCluster
import com.example.taipeibus.data.StopRouteEntry
import com.example.taipeibus.data.TaggedRoutePolyline
import com.example.taipeibus.data.TaipeiBusLocalCacheDb
import com.example.taipeibus.data.TaipeiBusRepository
import com.example.taipeibus.data.ViewportFilterHelper
import com.example.taipeibus.data.YouBikeColorTier
import com.example.taipeibus.data.YouBikeStation
import com.example.taipeibus.data.buildArrivalHistoryDayOptions
import com.example.taipeibus.data.buildLast7DaysOptions
import com.example.taipeibus.data.etaSortRankSeconds
import com.example.taipeibus.data.util.TaipeiTimeParser
import com.example.taipeibus.domain.BusSearchEngine
import com.example.taipeibus.map.BusPoseInterpolator
import com.example.taipeibus.map.CameraViewport
import com.example.taipeibus.map.GeoJsonSerializer
import com.example.taipeibus.map.GeoMathUtils
import com.example.taipeibus.map.GeoPoint
import com.example.taipeibus.map.MapTileNetworkConfig
import com.example.taipeibus.map.RenderedBusPose
import com.example.taipeibus.platform.CachedBlobRecord
import com.example.taipeibus.platform.CachedLiveMetadata
import com.example.taipeibus.platform.HttpByteResponse
import com.example.taipeibus.platform.PlatformHttpClient
import com.example.taipeibus.platform.PlatformLocalCacheStore
import com.example.taipeibus.proto.v1.BatchRouteShapesResponse
import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.CompactStopRecord
import com.example.taipeibus.proto.v1.EstimateRecord
import com.example.taipeibus.proto.v1.LiveDelta
import com.example.taipeibus.proto.v1.LiveSnapshot
import com.example.taipeibus.proto.v1.RouteActiveCount
import com.example.taipeibus.proto.v1.RouteMetaRecord
import com.example.taipeibus.proto.v1.RouteShapeResponse
import com.example.taipeibus.proto.v1.RouteStopsRecord
import com.example.taipeibus.proto.v1.ServerMessage
import com.example.taipeibus.proto.v1.StaticBundle
import com.example.taipeibus.proto.v1.StaticManifest
import com.example.taipeibus.proto.v1.StopCatalogRecord
import com.example.taipeibus.proto.v1.SubRouteShape
import com.example.taipeibus.proto.v1.YouBikeAvailabilityRecord
import com.example.taipeibus.proto.v1.YouBikeRecord
import com.example.taipeibus.proto.v1.YouBikeStaticCatalog
import com.example.taipeibus.proto.v1.YouBikeStaticRecord
import com.example.taipeibus.shared.CoordPacker
import com.example.taipeibus.shared.TaipeiTimeUtils
import com.example.taipeibus.shared.TaiwanMapBounds
import com.example.taipeibus.ui.BusMapUiState
import com.example.taipeibus.ui.MapSelectionState
import com.example.taipeibus.ui.bus.computeRouteStopBusPositions
import com.example.taipeibus.ui.util.cityNameTwNonComposable
import com.example.taipeibus.ui.util.displayTextNonComposable
import com.example.taipeibus.ui.util.formatLocationTimeDiffNonComposable
import com.example.taipeibus.ui.util.shortMapLabel
import com.example.taipeibus.update.AndroidPlatformAppUpdater
import com.example.taipeibus.update.AppUpdateCheckResult
import com.example.taipeibus.update.AppVersionComparator
import com.example.taipeibus.update.ReleaseSha256Parser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.geojson.FeatureCollection
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class ComposeAppUnitTest {
    @Test
    fun liveStreamAccumulator_appliesProtobufSnapshotAndDeltasAccurately() {
        val route307 = BusRouteMeta(
            id = 101,
            pathAttributeId = 1010,
            nameZh = "307",
            nameEn = "307",
            pathAttributeName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
        )
        val routesById = mapOf(101 to route307)
        val routesByPath = mapOf(1010 to route307)
        val accumulator = LiveStreamAccumulator()

        val initialProto = ServerMessage(
            snapshot = LiveSnapshot(
                revision = 10L,
                server_time_ms = 1_760_000_000_000L,
                bus_update_time = "2026-11-02 21:27:06",
                total_active_buses = 1200,
                buses = listOf(
                    BusRecord(
                        bus_id = "EAA-105",
                        main_route_id = 101,
                        path_attribute_id = 1010,
                        go_back = 0,
                        lat_e6 = CoordPacker.toE6(25.0462),
                        lon_e6 = CoordPacker.toE6(121.5175),
                        speed = 25,
                        azimuth_x10 = 905,
                        car_type = 1,
                        duty_status = 1,
                        bus_status = 0,
                        data_time_epoch_ms = 1_760_000_000_000L,
                    ),
                    BusRecord(
                        bus_id = "KKA-202",
                        main_route_id = 101,
                        path_attribute_id = 1010,
                        go_back = 1,
                        lat_e6 = CoordPacker.toE6(25.0500),
                        lon_e6 = CoordPacker.toE6(121.5200),
                        speed = 18,
                        azimuth_x10 = 2700,
                    ),
                ),
                youbike_stations = listOf(
                    YouBikeRecord(
                        station_no = "500101001",
                        area_code_num = 0,
                        name_tw = "捷運科技大樓站",
                        district_tw = "大安區",
                        address_tw = "復興南路二段",
                        status = 1,
                        total_spaces = 28,
                        available_bikes = 23,
                        ordinary_bikes = 21,
                        electric_bikes = 2,
                        empty_spaces = 4,
                        lat_e6 = CoordPacker.toE6(25.02605),
                        lon_e6 = CoordPacker.toE6(121.5436),
                        updated_at = "2026-11-02 21:49:32",
                    ),
                ),
                estimates = listOf(
                    EstimateRecord(stop_id = 5001, route_id = 101, estimate_seconds = 120, go_back = 0),
                ),
            ),
        )
        // Round-trip through Wire binary encoding
        val decodedSnapshot = ServerMessage.ADAPTER.decode(ServerMessage.ADAPTER.encode(initialProto))
        val state1 = accumulator.apply(decodedSnapshot, routesById, routesByPath)!!
        assertEquals(2, state1.buses.size)
        assertEquals("307", state1.busesById["EAA-105"]!!.routeName)
        assertEquals("板橋前站", state1.busesById["EAA-105"]!!.destinationZh)
        assertEquals(90.5f, state1.busesById["EAA-105"]!!.azimuth, 1e-2f)
        assertEquals(1, state1.youBikeStations.size)
        assertEquals(120, state1.estimatesByStopId[5001]!!.estimateSeconds)

        // Apply delta: move EAA-105, remove KKA-202, update ETA
        val deltaProto = ServerMessage(
            delta = LiveDelta(
                base_revision = 10L,
                revision = 11L,
                server_time_ms = 1_760_000_006_000L,
                bus_update_time = "2026-11-02 21:27:12",
                total_active_buses = 1199,
                bus_upserts = listOf(
                    BusRecord(
                        bus_id = "EAA-105",
                        main_route_id = 101,
                        path_attribute_id = 1010,
                        go_back = 0,
                        lat_e6 = CoordPacker.toE6(25.0470),
                        lon_e6 = CoordPacker.toE6(121.5190),
                        speed = 30,
                        azimuth_x10 = 920,
                    ),
                ),
                bus_removals = listOf("KKA-202"),
                estimate_upserts = listOf(
                    EstimateRecord(stop_id = 5001, route_id = 101, estimate_seconds = 60, go_back = 0),
                ),
            ),
        )
        val decodedDelta = ServerMessage.ADAPTER.decode(ServerMessage.ADAPTER.encode(deltaProto))
        val state2 = accumulator.apply(decodedDelta, routesById, routesByPath)!!
        assertTrue(state2.busesChanged)
        assertFalse(state2.youBikeChanged)
        assertTrue(state2.estimatesChanged)
        assertEquals(1, state2.buses.size)
        assertNull(state2.busesById["KKA-202"])
        assertEquals(25.0470, state2.busesById["EAA-105"]!!.latitude, 1e-6)
        assertEquals(60, state2.estimatesByStopId[5001]!!.estimateSeconds)
    }

    @Test
    fun viewportFilterHelper_pads3xAndTriggersEarlyPrefetchWithHysteresis() {
        val initial = CameraViewport(
            minLat = 25.02,
            maxLat = 25.06,
            minLon = 121.50,
            maxLon = 121.54,
            zoom = 14.0,
        )
        // 3.0x bbox = +100% span on each side: [24.98, 25.10] x [121.46, 121.58]
        val padded = ViewportFilterHelper.computePaddedBBox(initial)
        assertEquals(CoordPacker.toE6(24.98), padded.min_lat_e6)
        assertEquals(CoordPacker.toE6(25.10), padded.max_lat_e6)
        assertEquals(CoordPacker.toE6(121.46), padded.min_lon_e6)
        assertEquals(CoordPacker.toE6(121.58), padded.max_lon_e6)

        // Moderate pan well inside the 3.0x buffer does not re-subscribe yet
        val moderatePan = initial.copy(minLat = 25.035, maxLat = 25.075)
        assertFalse(ViewportFilterHelper.needsFilterUpdateForViewport(moderatePan, padded, 14.0))

        // Approaching within 35% of screen span from padded edge triggers early prefetch
        val earlyEdgePan = initial.copy(minLat = 25.05, maxLat = 25.09)
        assertTrue(ViewportFilterHelper.needsFilterUpdateForViewport(earlyEdgePan, padded, 14.0))

        // Crossing bus zoom threshold (10.5) triggers update
        val crossedBusZoom = initial.copy(zoom = 10.0)
        assertTrue(ViewportFilterHelper.needsFilterUpdateForViewport(crossedBusZoom, padded, 11.0))
    }

    @Test
    fun liveStreamAccumulator_hydratesCacheMergesSlimYouBikeTracksRouteCountsAndRetainsCache() {
        val route307 = BusRouteMeta(
            id = 101,
            pathAttributeId = 1010,
            nameZh = "307",
            nameEn = "307",
            pathAttributeName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
        )
        val routesById = mapOf(101 to route307)
        val routesByPath = mapOf(1010 to route307)
        val accumulator = LiveStreamAccumulator()

        val cachedStation = YouBikeStation(
            stationNo = "500101001",
            areaCode = YouBikeStation.AREA_CODE_TAIPEI,
            nameTw = "捷運科技大樓站",
            districtTw = "大安區",
            addressTw = "復興南路二段",
            status = 1,
            totalSpaces = 28,
            availableBikes = 10,
            ordinaryBikes = 8,
            electricBikes = 2,
            emptySpaces = 18,
            forbiddenSpaces = 0,
            latitude = 25.02605,
            longitude = 121.5436,
            updatedAt = "2026-11-02 21:00:00",
        )
        val cachedBus = BusInfo(
            busId = "OLD-001",
            routeId = "101",
            mainRouteId = 101,
            pathAttributeId = 1010,
            routeName = "307",
            subRouteName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
            goBack = "0",
            longitude = 121.52,
            latitude = 25.04,
            speed = 20,
            azimuth = 90f,
            carType = "1",
            dutyStatus = "1",
            busStatus = "0",
            dataTime = "2026-11-02 21:00:00",
        )

        val t0 = 1_000_000L
        val hydrated = accumulator.hydrateFromCache(
            buses = listOf(cachedBus),
            youBikeStations = listOf(cachedStation),
            routeActiveCounts = mapOf(101 to RouteActiveCountInfo(101, goCount = 12, backCount = 9)),
            busUpdateTime = "2026-11-02 21:00:00",
            totalActiveBuses = 1400,
            nowMs = t0,
        )
        assertEquals(1, hydrated.buses.size)
        assertEquals(1, hydrated.youBikeStations.size)
        assertEquals(21, hydrated.routeActiveCounts[101]!!.totalCount)

        // Apply slim YouBike snapshot + new bus with retainCache=true:
        // OLD-001 stays in cache (within 180s TTL), slim YouBike updates counts while keeping name/coords
        val snap = ServerMessage(
            snapshot = LiveSnapshot(
                revision = 20L,
                server_time_ms = t0 + 10_000L,
                bus_update_time = "2026-11-02 21:00:10",
                total_active_buses = 1410,
                buses = listOf(
                    BusRecord(
                        bus_id = "NEW-002",
                        main_route_id = 101,
                        path_attribute_id = 1010,
                        go_back = 1,
                        lat_e6 = CoordPacker.toE6(25.05),
                        lon_e6 = CoordPacker.toE6(121.53),
                    ),
                ),
                youbike_availability = listOf(
                    YouBikeAvailabilityRecord(
                        station_no = "500101001",
                        status = 1,
                        available_bikes = 15,
                        ordinary_bikes = 12,
                        electric_bikes = 3,
                        empty_spaces = 13,
                        forbidden_spaces = 0,
                        updated_at = "2026-11-02 21:00:10",
                    ),
                    YouBikeAvailabilityRecord(
                        station_no = "999999999", // unknown station triggers catalog re-sync flag
                        status = 1,
                        available_bikes = 5,
                        ordinary_bikes = 5,
                        electric_bikes = 0,
                        empty_spaces = 5,
                    ),
                ),
                route_active_counts = listOf(
                    RouteActiveCount(main_route_id = 101, go_count = 14, back_count = 10, other_count = 1),
                ),
            ),
        )
        val state2 = accumulator.apply(
            message = snap,
            routesById = routesById,
            routesByPathAttr = routesByPath,
            retainCache = true,
            nowMs = t0 + 10_000L,
        )!!
        assertEquals(2, state2.buses.size)
        assertNotNull(state2.busesById["OLD-001"])
        assertNotNull(state2.busesById["NEW-002"])
        assertTrue(state2.hasUnknownYouBikeStation)
        val updatedSt = state2.youBikeByNo["500101001"]!!
        assertEquals("捷運科技大樓站", updatedSt.nameTw)
        assertEquals(12, updatedSt.ordinaryBikes)
        assertEquals(3, updatedSt.electricBikes)
        assertEquals(13, updatedSt.emptySpaces)
        assertEquals(25, state2.routeActiveCounts[101]!!.totalCount)

        // After >180s without refresh, OLD-001 is lazily pruned while NEW-002 stays when updated
        val state3 = accumulator.apply(
            message = ServerMessage(
                delta = LiveDelta(
                    base_revision = 20L,
                    revision = 21L,
                    bus_upserts = listOf(
                        BusRecord(
                            bus_id = "NEW-002",
                            main_route_id = 101,
                            path_attribute_id = 1010,
                            go_back = 1,
                            lat_e6 = CoordPacker.toE6(25.051),
                            lon_e6 = CoordPacker.toE6(121.531),
                        ),
                    ),
                ),
            ),
            routesById = routesById,
            routesByPathAttr = routesByPath,
            retainCache = true,
            nowMs = t0 + LiveStreamAccumulator.STALE_BUS_TTL_MS + 5_000L,
        )!!
        assertNull(state3.busesById["OLD-001"])
        assertNotNull(state3.busesById["NEW-002"])
    }

    @Test
    fun buildYouBikeGeoJsonForViewport_cullsDistantStationsAndRespectsMinRenderZoom() {
        val near = YouBikeStation(
            stationNo = "5001",
            areaCode = YouBikeStation.AREA_CODE_TAIPEI,
            nameTw = "近站",
            districtTw = "中正區",
            addressTw = "忠孝西路",
            status = 1,
            totalSpaces = 20,
            availableBikes = 10,
            ordinaryBikes = 10,
            electricBikes = 0,
            emptySpaces = 10,
            forbiddenSpaces = 0,
            latitude = 25.0462,
            longitude = 121.5175,
            updatedAt = "2026-11-02 21:00:00",
        )
        val far = near.copy(stationNo = "5002", nameTw = "遠站", latitude = 25.1800, longitude = 121.4400)
        val zoomedInViewport = CameraViewport(
            minLat = 25.04,
            maxLat = 25.05,
            minLon = 121.51,
            maxLon = 121.52,
            zoom = 14.5,
        )
        val (jsonIn, renderedIn) = GeoJsonSerializer.buildYouBikeGeoJsonForViewport(
            stations = listOf(near, far),
            selectedStationNo = null,
            viewport = zoomedInViewport,
        )
        assertEquals(listOf("5001"), renderedIn.map { it.stationNo })
        assertEquals(1, FeatureCollection.fromJson(jsonIn).features()!!.size)

        // When zoomed out below 13.0, only the selected station (if any) is rendered
        val zoomedOutViewport = zoomedInViewport.copy(zoom = 11.5)
        val (_, renderedOutNone) = GeoJsonSerializer.buildYouBikeGeoJsonForViewport(
            stations = listOf(near, far),
            selectedStationNo = null,
            viewport = zoomedOutViewport,
        )
        assertTrue(renderedOutNone.isEmpty())

        val (_, renderedOutSelected) = GeoJsonSerializer.buildYouBikeGeoJsonForViewport(
            stations = listOf(near, far),
            selectedStationNo = "5002",
            viewport = zoomedOutViewport,
        )
        assertEquals(listOf("5002"), renderedOutSelected.map { it.stationNo })
    }

    @Test
    fun lerpAngleDegrees_takesShortestArcAcrossNorthWrap() {
        assertEquals(0f, GeoMathUtils.lerpAngleDegrees(350f, 10f, 0.5f), 1e-3f)
        assertEquals(0f, GeoMathUtils.lerpAngleDegrees(10f, 350f, 0.5f), 1e-3f)
        val bearingEast = GeoMathUtils.computeBearingDegrees(25.04, 121.51, 25.04, 121.53)
        assertTrue(bearingEast in 88f..92f)
    }

    @Test
    fun parseTaipeiDataTimeMillis_matchesAsiaTaipeiAndFormatsTimeDiff() {
        val sample = "2026-11-02 21:27:06"
        val parsed = TaipeiTimeParser.parseTaipeiDataTimeMillis(sample)
        assertNotNull(parsed)

        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Taipei")
        }
        assertEquals(sdf.parse(sample)!!.time, parsed!!)

        val bus = BusInfo(
            busId = "733-FW",
            routeId = "10283",
            mainRouteId = 10283,
            pathAttributeId = 10283,
            routeName = "235",
            subRouteName = "235",
            departureZh = "新莊",
            destinationZh = "國父紀念館",
            providerName = "首都客運",
            goBack = "0",
            longitude = 121.52,
            latitude = 25.04,
            speed = 32,
            azimuth = 90f,
            carType = "1",
            dutyStatus = "1",
            busStatus = "0",
            dataTime = sample,
        )
        assertEquals("剛剛", bus.formatLocationTimeDiffNonComposable(parsed + 500L))
        assertEquals("14秒前", bus.formatLocationTimeDiffNonComposable(parsed + 14_000L))
        assertEquals("2分5秒前", bus.formatLocationTimeDiffNonComposable(parsed + 125_000L))
    }

    @Test
    fun stopEtaInfo_formatsEstimatedArrivalStates() {
        val arriving = StopEtaInfo(stopId = 1, estimateSeconds = 25, goBack = "0")
        assertEquals(EtaStatusCategory.ARRIVING, arriving.category)
        assertEquals("進站中", arriving.displayTextNonComposable())

        val fiveMin = StopEtaInfo(stopId = 2, estimateSeconds = 310, goBack = "0")
        assertEquals(EtaStatusCategory.MINUTES, fiveMin.category)
        assertEquals("約 5 分", fiveMin.displayTextNonComposable())

        val notDeparted = StopEtaInfo(stopId = 3, estimateSeconds = -1, goBack = "0")
        assertEquals(EtaStatusCategory.INACTIVE, notDeparted.category)
        assertEquals("尚未發車", notDeparted.displayTextNonComposable())

        val lastBusPassed = StopEtaInfo(stopId = 4, estimateSeconds = -3, goBack = "0")
        val unknownEta: StopEtaInfo? = null
        val sortedByEta = listOf(unknownEta, lastBusPassed, fiveMin, notDeparted, arriving)
            .sortedBy { it.etaSortRankSeconds() }
        assertEquals(
            listOf(arriving, fiveMin, notDeparted, lastBusPassed, unknownEta),
            sortedByEta,
        )
    }

    @Test
    fun buildBusesGeoJsonString_assignsSelectedPinnedSameLineAndOtherTiers_andSupportsLineFilter() {
        fun sampleBus(id: String, mainRoute: Int, name: String, goBack: String = "0") = BusInfo(
            busId = id,
            routeId = mainRoute.toString(),
            mainRouteId = mainRoute,
            pathAttributeId = mainRoute,
            routeName = name,
            subRouteName = name,
            departureZh = "起站",
            destinationZh = "訖站",
            providerName = "客運",
            goBack = goBack,
            longitude = 121.52,
            latitude = 25.04,
            speed = 30,
            azimuth = 90f,
            carType = "1",
            dutyStatus = "1",
            busStatus = "0",
            dataTime = "2026-11-02 21:10:00",
        )

        val buses = listOf(
            sampleBus("BUS-SEL", 101, "307", goBack = "0"),
            sampleBus("BUS-SAME", 101, "307", goBack = "0"),
            sampleBus("BUS-OPP", 101, "307", goBack = "1"),
            sampleBus("BUS-PIN1", 202, "299", goBack = "0"),
            sampleBus("BUS-PIN2", 101, "307", goBack = "0"),
            sampleBus("BUS-PINLINE", 404, "紅30", goBack = "0"),
            sampleBus("BUS-OTHER", 303, "藍26", goBack = "0"),
        )
        val poses = buses.associateBy(
            keySelector = { it.busId },
            valueTransform = { RenderedBusPose(it.longitude, it.latitude, it.azimuth) },
        )

        val json = GeoJsonSerializer.buildBusesGeoJsonString(
            buses = buses,
            poses = poses,
            selectedBusId = "BUS-SEL",
            selectedLineKey = "101",
            activeGoBack = "0",
            pinnedBusIds = setOf("BUS-PIN1", "BUS-PIN2"),
            pinnedLineKeys = setOf("404"),
            onlySelectedLine = false,
        )

        val fc = FeatureCollection.fromJson(json)
        val tierById = fc.features()!!.associate {
            it.getStringProperty("busId") to it.getNumberProperty("tier").toInt()
        }

        assertEquals(GeoJsonSerializer.TIER_SELECTED, tierById["BUS-SEL"])
        assertEquals(GeoJsonSerializer.TIER_SAME_LINE, tierById["BUS-SAME"])
        assertEquals(GeoJsonSerializer.TIER_SAME_LINE_OPPOSITE, tierById["BUS-OPP"])
        assertEquals(GeoJsonSerializer.TIER_PINNED, tierById["BUS-PIN1"])
        assertEquals(GeoJsonSerializer.TIER_PINNED, tierById["BUS-PIN2"])
        assertEquals(GeoJsonSerializer.TIER_PINNED, tierById["BUS-PINLINE"])
        assertEquals(GeoJsonSerializer.TIER_OTHER, tierById["BUS-OTHER"])

        // Verify unused properties were stripped from Bus GeoJSON
        val sampleFeature = fc.features()!!.first()
        assertFalse(sampleFeature.hasProperty("routeId"))
        assertFalse(sampleFeature.hasProperty("lineKey"))
        assertFalse(sampleFeature.hasProperty("direction"))
        assertFalse(sampleFeature.hasProperty("speed"))
        assertTrue(sampleFeature.hasProperty("busId"))
        assertTrue(sampleFeature.hasProperty("routeName"))
        assertTrue(sampleFeature.hasProperty("azimuth"))
        assertTrue(sampleFeature.hasProperty("tier"))

        // When onlySelectedLine = true, only buses belonging to lineKey "101", pinnedLineKeys, or pinnedBusIds are included
        val filteredJson = GeoJsonSerializer.buildBusesGeoJsonString(
            buses = buses,
            poses = poses,
            selectedBusId = "BUS-SEL",
            selectedLineKey = "101",
            activeGoBack = "0",
            pinnedBusIds = setOf("BUS-PIN1", "BUS-PIN2"),
            onlySelectedLine = true,
        )
        val filteredFc = FeatureCollection.fromJson(filteredJson)
        val filteredIds = filteredFc.features()!!.map { it.getStringProperty("busId") }.toSet()
        assertEquals(setOf("BUS-SEL", "BUS-SAME", "BUS-OPP", "BUS-PIN1", "BUS-PIN2"), filteredIds)
        assertFalse(filteredIds.contains("BUS-OTHER"))

        // When includeOtherBuses = false (all-buses toggle off), selected/same-line/pinned remain visible
        val highlightedOnlyJson = GeoJsonSerializer.buildBusesGeoJsonString(
            buses = buses,
            poses = poses,
            selectedBusId = "BUS-SEL",
            selectedLineKey = "101",
            activeGoBack = "0",
            pinnedBusIds = setOf("BUS-PIN1", "BUS-PIN2"),
            pinnedLineKeys = setOf("404"),
            onlySelectedLine = false,
            includeOtherBuses = false,
        )
        val highlightedOnlyIds = FeatureCollection.fromJson(highlightedOnlyJson)
            .features()!!.map { it.getStringProperty("busId") }.toSet()
        assertEquals(
            setOf("BUS-SEL", "BUS-SAME", "BUS-OPP", "BUS-PIN1", "BUS-PIN2", "BUS-PINLINE"),
            highlightedOnlyIds,
        )
        assertFalse(highlightedOnlyIds.contains("BUS-OTHER"))

        // Viewport culling: culls normal buses outside overscan bounds while keeping selected, pinned, followed, and same-line
        val tightViewport = CameraViewport(
            minLat = 25.10,
            maxLat = 25.12,
            minLon = 121.60,
            maxLon = 121.62,
            zoom = 15.0,
        )
        val culledJson = GeoJsonSerializer.buildBusesGeoJsonString(
            buses = buses,
            poses = poses,
            selectedBusId = "BUS-SEL",
            selectedLineKey = "101",
            activeGoBack = "0",
            pinnedBusIds = setOf("BUS-PIN1", "BUS-PIN2"),
            pinnedLineKeys = setOf("404"),
            onlySelectedLine = false,
            viewport = tightViewport,
        )
        val culledIds = FeatureCollection.fromJson(culledJson)
            .features()!!.map { it.getStringProperty("busId") }.toSet()
        assertEquals(
            setOf("BUS-SEL", "BUS-SAME", "BUS-OPP", "BUS-PIN1", "BUS-PIN2", "BUS-PINLINE"),
            culledIds,
        )
        assertFalse(culledIds.contains("BUS-OTHER"))
    }

    @Test
    fun youBikeProtoMapper_resolvesCityAndCompactSpriteIds() {
        val taipeiStation = ProtoMappers.toYouBikeStation(
            YouBikeRecord(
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
                lat_e6 = CoordPacker.toE6(25.02605),
                lon_e6 = CoordPacker.toE6(121.5436),
                updated_at = "2026-11-02 21:49:32",
            ),
        )
        assertEquals("臺北市", taipeiStation.cityNameTwNonComposable())
        assertEquals(21, taipeiStation.ordinaryBikes)
        assertEquals(2, taipeiStation.electricBikes)
        assertEquals(4, taipeiStation.emptySpaces)
        assertEquals(YouBikeColorTier.PLENTY, taipeiStation.colorTier)
        assertEquals("yb_l_0_21_4_2_0", taipeiStation.markerImageId(selected = false, isDarkTheme = false))
        assertEquals("yb_d_0_21_4_2_1", taipeiStation.markerImageId(selected = true, isDarkTheme = true))

        val newTaipeiStation = ProtoMappers.toYouBikeStation(
            YouBikeRecord(
                station_no = "500201005",
                area_code_num = 5,
                name_tw = "板橋火車站",
                district_tw = "板橋區",
                address_tw = "站前路",
                status = 1,
                total_spaces = 30,
                available_bikes = 3,
                ordinary_bikes = 0,
                electric_bikes = 3,
                empty_spaces = 27,
                forbidden_spaces = 0,
                lat_e6 = CoordPacker.toE6(25.0145),
                lon_e6 = CoordPacker.toE6(121.4637),
                updated_at = "2026-11-02 21:49:34",
            ),
        )
        assertEquals("新北市", newTaipeiStation.cityNameTwNonComposable())
        assertEquals(0, newTaipeiStation.ordinaryBikes)
        assertEquals(3, newTaipeiStation.electricBikes)
        assertEquals(27, newTaipeiStation.emptySpaces)
        assertEquals(YouBikeColorTier.NO_ORDINARY_BIKES, newTaipeiStation.colorTier)
        assertEquals("yb_l_4_0_27_3_0", newTaipeiStation.markerImageId(selected = false, isDarkTheme = false))

        // Check remaining color tiers
        assertEquals(YouBikeColorTier.LOW_BIKES, YouBikeColorTier.resolve(1, ordinaryBikes = 2, emptySpaces = 8))
        assertEquals(YouBikeColorTier.LOW_SPACES, YouBikeColorTier.resolve(1, ordinaryBikes = 8, emptySpaces = 2))
        assertEquals(YouBikeColorTier.NO_SPACES, YouBikeColorTier.resolve(1, ordinaryBikes = 10, emptySpaces = 0))
        assertEquals(YouBikeColorTier.UNAVAILABLE, YouBikeColorTier.resolve(2, ordinaryBikes = 5, emptySpaces = 5))
    }

    @Test
    fun busSearchEngine_searchesBusLinesAndLicensePlatesWithNormalization() {
        fun bus(
            plate: String,
            mainId: Int,
            routeName: String,
            goBack: String = "0",
            dep: String = "撫遠街",
            dest: String = "板橋前站",
        ) = BusInfo(
            busId = plate,
            routeId = mainId.toString(),
            mainRouteId = mainId,
            pathAttributeId = mainId,
            routeName = routeName,
            subRouteName = routeName,
            departureZh = dep,
            destinationZh = dest,
            providerName = "臺北客運",
            goBack = goBack,
            longitude = 121.52,
            latitude = 25.04,
            speed = 25,
            azimuth = 180f,
            carType = "1",
            dutyStatus = "1",
            busStatus = "0",
            dataTime = "2026-11-02 22:00:00",
        )

        val liveBuses = listOf(
            bus(plate = "EAA-105", mainId = 101, routeName = "307", goBack = "0"),
            bus(plate = "EAL-208", mainId = 101, routeName = "307", goBack = "1"),
            bus(plate = "KKA-0912", mainId = 202, routeName = "紅30", dep = "故宮", dest = "捷運劍潭站"),
        )
        val allRoutes = listOf(
            BusRouteMeta(
                id = 101,
                pathAttributeId = 1010,
                nameZh = "307",
                nameEn = "307",
                pathAttributeName = "307",
                departureZh = "撫遠街",
                destinationZh = "板橋前站",
                providerName = "臺北客運",
            ),
            BusRouteMeta(
                id = 202,
                pathAttributeId = 2020,
                nameZh = "紅30",
                nameEn = "R30",
                pathAttributeName = "紅30",
                departureZh = "故宮",
                destinationZh = "捷運劍潭站",
                providerName = "中興巴士",
            ),
            BusRouteMeta(
                id = 303,
                pathAttributeId = 3030,
                nameZh = "市民小巴9",
                nameEn = "M9",
                pathAttributeName = "市民小巴9",
                departureZh = "大佳河濱公園",
                destinationZh = "捷運忠孝新生站",
                providerName = "東南客運",
            ),
        )

        // 1. License plate search ignores hyphens/spaces/Unicode dashes and case
        val plateHit = BusSearchEngine.search(
            query = "eaa 105",
            tab = SearchFilterTab.ALL,
            liveBuses = liveBuses,
            allRoutes = allRoutes,
            pinnedBusIds = emptySet(),
        )
        assertEquals(1, plateHit.buses.size)
        assertEquals("EAA-105", plateHit.buses[0].busId)

        val unicodeDashPlateHit = BusSearchEngine.search(
            query = "KKA—0912",
            tab = SearchFilterTab.ROUTES,
            liveBuses = liveBuses,
            allRoutes = allRoutes,
            pinnedBusIds = emptySet(),
        )
        assertEquals(1, unicodeDashPlateHit.buses.size)
        assertEquals("KKA-0912", unicodeDashPlateHit.buses[0].busId)

        // 2. Partial license plate search
        val partialPlateHit = BusSearchEngine.search(
            query = "0912",
            tab = SearchFilterTab.PLATES,
            liveBuses = liveBuses,
            allRoutes = allRoutes,
            pinnedBusIds = emptySet(),
        )
        assertEquals(0, partialPlateHit.lines.size)
        assertEquals(1, partialPlateHit.buses.size)
        assertEquals("KKA-0912", partialPlateHit.buses[0].busId)

        // 3. Bus line search aggregates live Go/Back buses
        val line307 = BusSearchEngine.search(
            query = "307",
            tab = SearchFilterTab.ROUTES,
            liveBuses = liveBuses,
            allRoutes = allRoutes,
            pinnedBusIds = setOf("EAL-208"),
        )
        assertEquals(0, line307.buses.size)
        assertEquals(1, line307.lines.size)
        assertEquals("307", line307.lines[0].routeName)
        assertEquals(2, line307.lines[0].activeBusCount)
        assertEquals(1, line307.lines[0].goCount)
        assertEquals(1, line307.lines[0].backCount)
        assertEquals(1, line307.lines[0].pinnedCount)

        // 4. Static route search finds routes even when 0 buses are currently active, including by endpoint
        val inactiveLine = BusSearchEngine.search(
            query = "忠孝新生",
            tab = SearchFilterTab.ALL,
            liveBuses = liveBuses,
            allRoutes = allRoutes,
            pinnedBusIds = emptySet(),
        )
        assertEquals(1, inactiveLine.lines.size)
        assertEquals("市民小巴9", inactiveLine.lines[0].routeName)
        assertEquals(0, inactiveLine.lines[0].activeBusCount)

        // 5. Citywide routeActiveCounts populate accurate counts even when liveBuses is viewport-scoped
        val withCityCounts = BusSearchEngine.search(
            query = "",
            tab = SearchFilterTab.ROUTES,
            liveBuses = emptyList(),
            allRoutes = allRoutes,
            pinnedBusIds = emptySet(),
            routeActiveCounts = mapOf(
                101 to RouteActiveCountInfo(101, goCount = 18, backCount = 15),
                202 to RouteActiveCountInfo(202, goCount = 4, backCount = 3),
            ),
        )
        assertEquals("307", withCityCounts.lines[0].routeName)
        assertEquals(33, withCityCounts.lines[0].activeBusCount)
        assertEquals(18, withCityCounts.lines[0].goCount)
        assertEquals(15, withCityCounts.lines[0].backCount)
        assertEquals("紅30", withCityCounts.lines[1].routeName)
        assertEquals(7, withCityCounts.lines[1].activeBusCount)
    }

    @Test
    fun busSearchEngine_searchesStationsAndFiltersPassingRoutes() {
        val sampleStops = listOf(
            BusStopSearchResult(
                stopNameZh = "臺北車站(忠孝)",
                stopNameEn = "Taipei Main Station (Zhongxiao)",
                representativeStopId = 1001,
                longitude = 121.5175,
                latitude = 25.0462,
                routeCount = 24,
                sampleRouteNames = listOf("307", "299", "262", "藍1"),
                address = "忠孝西路一段",
            ),
            BusStopSearchResult(
                stopNameZh = "捷運公館站",
                stopNameEn = "MRT Gongguan Sta.",
                representativeStopId = 2002,
                longitude = 121.5342,
                latitude = 25.0148,
                routeCount = 18,
                sampleRouteNames = listOf("羅斯福路幹線", "672", "208"),
                address = "羅斯福路四段",
            ),
        )

        val stopHits = BusSearchEngine.search(
            query = "台北車站",
            tab = SearchFilterTab.STOPS,
            liveBuses = emptyList(),
            allRoutes = emptyList(),
            allStops = sampleStops,
            pinnedBusIds = emptySet(),
        )
        assertEquals(1, stopHits.stops.size)
        assertEquals("臺北車站(忠孝)", stopHits.stops[0].stopNameZh)

        val route307 = StopRouteEntry(
            lineKey = "101",
            mainRouteId = 101,
            routeName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
            goBack = "0",
            stopId = 5001,
            seqNo = 10,
            passingStopNames = setOf("臺北車站(忠孝)", "西門市場", "板橋公車站"),
            subsequentStopOffsets = mapOf("西門市場" to 2, "板橋公車站" to 12),
        )
        val route299 = StopRouteEntry(
            lineKey = "202",
            mainRouteId = 202,
            routeName = "299",
            departureZh = "永春高中",
            destinationZh = "輔仁大學",
            providerName = "大都會客運",
            goBack = "0",
            stopId = 5002,
            seqNo = 8,
            passingStopNames = setOf("臺北車站(忠孝)", "捷運新埔站"),
            subsequentStopOffsets = mapOf("捷運新埔站" to 6),
        )
        val route262 = StopRouteEntry(
            lineKey = "303",
            mainRouteId = 303,
            routeName = "262",
            departureZh = "宏國德霖科技大學",
            destinationZh = "民生社區",
            providerName = "大都會客運",
            goBack = "1",
            stopId = 5003,
            seqNo = 15,
            passingStopNames = setOf("西門市場", "臺北車站(忠孝)"),
            subsequentStopOffsets = emptyMap(), // already passed 西門市場 earlier in this direction
        )

        val cluster = StopLocationCluster(
            code = "A",
            nameZh = "臺北車站(忠孝)",
            latitude = 25.0462,
            longitude = 121.5175,
            address = "忠孝西路一段",
            directionHint = "往板橋",
            stopIds = setOf(5001, 5002, 5003),
            routes = listOf(route262, route299, route307),
            routeLinesByLineKey = emptyMap(),
        )

        // Filtering by "西門" matches 307 (2 stops ahead) and 262 (via stop), sorting forward match 307 first
        val ximenFiltered = cluster.filteredRoutes("西門")
        assertEquals(listOf("307", "262"), ximenFiltered.map { it.routeName })
        assertEquals("西門市場" to 2, route307.resolveMatchedPassingStop("西門"))
        assertEquals("西門市場" to null, route262.resolveMatchedPassingStop("西門"))
        assertNull(route299.resolveMatchedPassingStop("西門"))

        // Candidate stop filtering normalizes 臺/台 and ranks prefix matches
        val candidates = listOf(
            PassingStopCandidate(stopNameZh = "西門市場", routeCount = 2, forwardRouteCount = 1),
            PassingStopCandidate(stopNameZh = "板橋公車站", routeCount = 1, forwardRouteCount = 1),
            PassingStopCandidate(stopNameZh = "臺北郵局", routeCount = 3, forwardRouteCount = 2),
        )
        val matchedCandidates = BusSearchEngine.filterPassingStopCandidates(candidates, "台北")
        assertEquals(1, matchedCandidates.size)
        assertEquals("臺北郵局", matchedCandidates[0].stopNameZh)
    }

    @Test
    fun zeroAllocationGeoJsonBuilders_produceValidFixedPointFeatureCollections() {
        val sb6 = StringBuilder()
        GeoJsonSerializer.appendFixed6(sb6, 121.5645012)
        sb6.append(',')
        GeoJsonSerializer.appendFixed6(sb6, -0.004321)
        assertEquals("121.564501,-0.004321", sb6.toString())

        val sb1 = StringBuilder()
        GeoJsonSerializer.appendFixed1(sb1, 275.46f)
        assertEquals("275.5", sb1.toString())

        val routeJson = GeoJsonSerializer.buildRouteLineGeoJsonString(
            listOf(
                listOf(
                    GeoPoint.fromLngLat(121.5175, 25.0462),
                    GeoPoint.fromLngLat(121.5645, 25.0339),
                ),
            ),
        )
        val routeFc = FeatureCollection.fromJson(routeJson)
        assertEquals(1, routeFc.features()!!.size)

        val stops = listOf(
            BusStop(
                id = 9001,
                routeId = 101,
                nameZh = "臺北車站(忠孝)",
                nameEn = "Taipei Main Station",
                seqNo = 1,
                goBack = "0",
                longitude = 121.5175,
                latitude = 25.0462,
                address = "忠孝西路一段",
            ),
        )
        val stopsJson = GeoJsonSerializer.buildStopsGeoJsonString(
            stops = stops,
            etas = mapOf(9001 to StopEtaInfo(stopId = 9001, estimateSeconds = 180, goBack = "0")),
            selectedStopId = 9001,
            shortEtaLabelProvider = { it.shortMapLabel() },
        )
        val stopsFc = FeatureCollection.fromJson(stopsJson)
        val stopFeature = stopsFc.features()!!.single()
        assertEquals(9001, stopFeature.getNumberProperty("stopId").toInt())
        assertEquals(1, stopFeature.getNumberProperty("stopSelected").toInt())
        assertEquals("1. 臺北車站(忠孝) · 3分", stopFeature.getStringProperty("stopLabel"))
        assertFalse(stopFeature.hasProperty("stopName"))
        assertFalse(stopFeature.hasProperty("seqNo"))
        assertFalse(stopFeature.hasProperty("etaText"))
    }

    @Test
    fun taggedStopRouteLinesAndStopBusTiers_preserveDirectionAndClickMetadata() {
        val taggedLines = listOf(
            TaggedRoutePolyline(
                lineKey = "101",
                mainRouteId = 101,
                routeName = "307",
                goBack = "0",
                stopId = 5501,
                points = listOf(
                    GeoPoint.fromLngLat(121.5175, 25.0462),
                    GeoPoint.fromLngLat(121.5250, 25.0470),
                ),
            ),
            TaggedRoutePolyline(
                lineKey = "101",
                mainRouteId = 101,
                routeName = "307",
                goBack = "1",
                stopId = null,
                points = listOf(
                    GeoPoint.fromLngLat(121.5250, 25.0472),
                    GeoPoint.fromLngLat(121.5175, 25.0464),
                ),
            ),
        )

        val geoJson = GeoJsonSerializer.buildTaggedRouteLinesGeoJsonString(taggedLines)
        val fc = FeatureCollection.fromJson(geoJson)
        val features = fc.features()!!
        assertEquals(2, features.size)
        assertEquals("101", features[0].getStringProperty(GeoJsonSerializer.PROP_LINE_KEY))
        assertEquals("0", features[0].getStringProperty(GeoJsonSerializer.PROP_GO_BACK))
        assertEquals(5501, features[0].getNumberProperty(GeoJsonSerializer.PROP_STOP_ID).toInt())
        assertEquals("101", features[1].getStringProperty(GeoJsonSerializer.PROP_LINE_KEY))
        assertEquals("1", features[1].getStringProperty(GeoJsonSerializer.PROP_GO_BACK))
        assertFalse(features[1].hasProperty(GeoJsonSerializer.PROP_STOP_ID))

        val servingBus = BusInfo(
            busId = "SERVING-0",
            routeId = "101",
            mainRouteId = 101,
            pathAttributeId = 101,
            routeName = "307",
            subRouteName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
            goBack = "0",
            longitude = 121.52,
            latitude = 25.046,
            speed = 25,
            azimuth = 90f,
            carType = "1",
            dutyStatus = "1",
            busStatus = "0",
            dataTime = "2026-11-02 22:00:00",
        )
        val oppositeBus = servingBus.copy(busId = "OPPOSITE-1", goBack = "1")
        val buses = listOf(servingBus, oppositeBus)

        val (_, highlightedStopBusJson) = GeoJsonSerializer.buildSplitBusesGeoJsonFromSnapshot(
            buses = buses,
            tracks = emptyMap(),
            selectedBusId = null,
            followingBusId = null,
            selectedLineKey = null,
            activeGoBack = null,
            activeStopLineKeys = setOf("101"),
            activeStopLineDirections = setOf("101" to "0"),
            pinnedBusIds = emptySet(),
            pinnedLineKeys = emptySet(),
        )
        val stopBusFc = FeatureCollection.fromJson(highlightedStopBusJson)
        val tiers = stopBusFc.features()!!.associate {
            it.getStringProperty("busId") to it.getNumberProperty("tier").toInt()
        }
        assertEquals(GeoJsonSerializer.TIER_SAME_LINE, tiers["SERVING-0"])
        assertEquals(GeoJsonSerializer.TIER_SAME_LINE_OPPOSITE, tiers["OPPOSITE-1"])
    }

    @Test
    fun buildBusesGeoJsonString_preservesPinnedBusesWhenOnlySelectedLineEnabled() {
        val bus307 = BusInfo(
            busId = "BUS-307",
            routeId = "101",
            mainRouteId = 101,
            pathAttributeId = 101,
            routeName = "307",
            subRouteName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
            goBack = "0",
            longitude = 121.52,
            latitude = 25.04,
            speed = 25,
            azimuth = 90f,
            carType = "1",
            dutyStatus = "1",
            busStatus = "0",
            dataTime = "2026-11-02 22:00:00",
        )
        val pinnedBus299 = bus307.copy(
            busId = "PINNED-299",
            routeId = "202",
            mainRouteId = 202,
            pathAttributeId = 202,
            routeName = "299",
            subRouteName = "299",
        )
        val unrelatedBus262 = bus307.copy(
            busId = "OTHER-262",
            routeId = "303",
            mainRouteId = 303,
            pathAttributeId = 303,
            routeName = "262",
            subRouteName = "262",
        )

        val json = GeoJsonSerializer.buildBusesGeoJsonString(
            buses = listOf(bus307, pinnedBus299, unrelatedBus262),
            poses = emptyMap(),
            selectedBusId = "BUS-307",
            followingBusId = null,
            selectedLineKey = "101",
            activeGoBack = "0",
            onlySelectedLine = true,
            pinnedBusIds = setOf("PINNED-299"),
            pinnedLineKeys = emptySet(),
        )
        val fc = FeatureCollection.fromJson(json)
        val ids = fc.features()!!.map { it.getStringProperty("busId") }.toSet()
        assertEquals(setOf("BUS-307", "PINNED-299"), ids)
    }

    @Test
    fun busMapUiState_memoizesDerivedStopAndPinnedProperties() {
        val bus307Go = BusInfo(
            busId = "EAA-105",
            routeId = "101",
            mainRouteId = 101,
            pathAttributeId = 101,
            routeName = "307",
            subRouteName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
            goBack = "0",
            longitude = 121.52,
            latitude = 25.04,
            speed = 25,
            azimuth = 90f,
            carType = "1",
            dutyStatus = "1",
            busStatus = "0",
            dataTime = "2026-11-02 22:00:00",
        )
        val route307Entry = StopRouteEntry(
            lineKey = "101",
            mainRouteId = 101,
            routeName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
            goBack = "0",
            stopId = 5001,
            seqNo = 10,
        )
        val cluster = StopLocationCluster(
            code = "A",
            nameZh = "臺北車站(忠孝)",
            latitude = 25.0462,
            longitude = 121.5175,
            address = "忠孝西路一段",
            directionHint = "往板橋",
            stopIds = setOf(5001),
            routes = listOf(route307Entry),
            routeLinesByLineKey = emptyMap(),
        )
        val uiState = BusMapUiState(
            buses = listOf(bus307Go),
            pinnedLineKeys = setOf("101"),
            selection = MapSelectionState.StopSelected(
                stopNameZh = "臺北車站(忠孝)",
                targetStopId = 5001,
                stopGroupOverlay = SelectedStopGroupOverlay(
                    stopNameZh = "臺北車站(忠孝)",
                    clusters = listOf(cluster),
                    selectedClusterCode = "A",
                ),
            ),
        )

        assertEquals(setOf("101"), uiState.activeStopLineKeys)
        assertEquals(setOf("101" to "0"), uiState.activeStopLineDirections)
        assertEquals(mapOf(("101" to "0") to 1), uiState.activeStopBusCountsByLineDirection)
        assertEquals(1, uiState.totalServingActiveBusCount)
        assertEquals(mapOf("101" to "307"), uiState.pinnedLineNames)
    }

    @Test
    fun liveStreamAccumulator_reusesUnchangedCollectionSnapshotsByReference() {
        val route307 = BusRouteMeta(
            id = 101,
            pathAttributeId = 1010,
            nameZh = "307",
            nameEn = "307",
            pathAttributeName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
        )
        val routesById = mapOf(101 to route307)
        val routesByPath = mapOf(1010 to route307)
        val accumulator = LiveStreamAccumulator()

        val snapMsg = ServerMessage(
            snapshot = LiveSnapshot(
                revision = 1L,
                buses = listOf(
                    BusRecord(
                        bus_id = "EAA-105",
                        main_route_id = 101,
                        path_attribute_id = 1010,
                        go_back = 0,
                        lat_e6 = CoordPacker.toE6(25.0462),
                        lon_e6 = CoordPacker.toE6(121.5175),
                    ),
                ),
                youbike_stations = listOf(
                    YouBikeRecord(
                        station_no = "500101001",
                        area_code_num = 0,
                        name_tw = "捷運科技大樓站",
                        status = 1,
                        total_spaces = 28,
                        available_bikes = 15,
                        ordinary_bikes = 12,
                        electric_bikes = 3,
                        empty_spaces = 13,
                        lat_e6 = CoordPacker.toE6(25.02605),
                        lon_e6 = CoordPacker.toE6(121.5436),
                    ),
                ),
                estimates = listOf(
                    EstimateRecord(stop_id = 5001, route_id = 101, estimate_seconds = 120, go_back = 0),
                ),
                route_active_counts = listOf(
                    RouteActiveCount(main_route_id = 101, go_count = 10, back_count = 8),
                ),
            ),
        )
        val s1 = accumulator.apply(ServerMessage.ADAPTER.decode(ServerMessage.ADAPTER.encodeByteString(snapMsg)), routesById, routesByPath)!!

        // Delta with only ETA update: buses, youBike, and routeActiveCounts must keep identical references
        val etaOnlyDelta = ServerMessage(
            delta = LiveDelta(
                base_revision = 1L,
                revision = 2L,
                estimate_upserts = listOf(
                    EstimateRecord(stop_id = 5001, route_id = 101, estimate_seconds = 90, go_back = 0),
                ),
            ),
        )
        val s2 = accumulator.apply(ServerMessage.ADAPTER.decode(ServerMessage.ADAPTER.encodeByteString(etaOnlyDelta)), routesById, routesByPath)!!
        assertTrue(s1.buses === s2.buses)
        assertTrue(s1.busesById === s2.busesById)
        assertTrue(s1.youBikeStations === s2.youBikeStations)
        assertTrue(s1.youBikeByNo === s2.youBikeByNo)
        assertTrue(s1.routeActiveCounts === s2.routeActiveCounts)
        assertFalse(s1.estimatesByStopId === s2.estimatesByStopId)
        assertEquals(90, s2.estimatesByStopId[5001]!!.estimateSeconds)
    }

    @Test
    fun metroRepository_appendFixed5MatchesLocaleUsFormatAndRoundTripsDiskBundle() {
        val samples = doubleArrayOf(
            121.517532,
            25.046256,
            121.000004,
            25.00009,
            121.999996,
            0.0,
            -0.00042,
            -121.517532,
        )
        for (v in samples) {
            val sb = StringBuilder()
            com.example.taipeibus.data.MetroGeoJsonBuilder.appendFixed5(sb, v)
            assertEquals(String.format(Locale.US, "%.5f", v), sb.toString())
        }

        val largeGeoJson = buildString {
            append("""{"type":"FeatureCollection","features":[""")
            repeat(800) { idx ->
                if (idx > 0) append(',')
                append("""{"type":"Feature","properties":{"i":$idx,"n":"臺北車站"}}""")
            }
            append("]}")
        }
        val original = com.example.taipeibus.data.MetroGeoJsonBundle(
            linesGeoJson = largeGeoJson,
            structuresGeoJson = """{"type":"FeatureCollection","features":[]}""",
            stationsGeoJson = """{"type":"FeatureCollection","features":[{"id":1}]}""",
            exitsGeoJson = """{"type":"FeatureCollection","features":[{"b":"M1"}]}""",
            exitBadges = linkedSetOf("1", "M1", "4A", "出"),
        )
        val bos = java.io.ByteArrayOutputStream()
        com.example.taipeibus.data.MetroRepository.serializeBundle(
            output = bos,
            bundle = original,
            apkLastModified = 1700000000123L,
            apkLength = 54321987L,
        )
        val bytes = bos.toByteArray()

        val restored = com.example.taipeibus.data.MetroRepository.deserializeBundle(
            input = java.io.ByteArrayInputStream(bytes),
            expectedApkLastModified = 1700000000123L,
            expectedApkLength = 54321987L,
        )
        assertEquals(original, restored)

        // Mismatched APK fingerprint must invalidate cache cleanly
        val invalidated = com.example.taipeibus.data.MetroRepository.deserializeBundle(
            input = java.io.ByteArrayInputStream(bytes),
            expectedApkLastModified = 1700000000999L,
            expectedApkLength = 54321987L,
        )
        assertNull(invalidated)
    }

    @Test
    fun busSearchEngine_fastPathPresortedStopsAndPinnedInactiveRoutesPreserveParity() {
        val routes = listOf(
            BusRouteMeta(101, 1010, "307", "307", "307", "撫遠街", "板橋前站", "臺北客運"),
            BusRouteMeta(202, 2020, "紅30", "R30", "紅30", "故宮", "捷運劍潭站", "中興巴士"),
            BusRouteMeta(303, 3030, "市民小巴9", "M9", "市民小巴9", "大佳河濱公園", "捷運忠孝新生站", "東南客運"),
        )
        val presortedStops = listOf(
            BusStopSearchResult("臺北車站(忠孝)", "Taipei Main Sta.", 1, 25.0462, 121.5175, "忠孝西路", 28),
            BusStopSearchResult("捷運公館站", "MRT Gongguan", 2, 25.0148, 121.5342, "羅斯福路", 18),
            BusStopSearchResult("西門市場", "Ximen Market", 3, 25.0421, 121.5078, "中華路", 15),
        )
        val blankRes = BusSearchEngine.search(
            query = "",
            tab = SearchFilterTab.ALL,
            liveBuses = emptyList(),
            allRoutes = routes,
            allStops = presortedStops,
            pinnedBusIds = emptySet(),
            pinnedLineKeys = setOf("303"),
            routeActiveCounts = mapOf(101 to RouteActiveCountInfo(101, goCount = 5, backCount = 4)),
        )
        // Pinned inactive route 303 ranks ahead of unpinned active route 101; inactive unpinned 202 is excluded
        assertEquals(listOf("市民小巴9", "307"), blankRes.lines.map { it.routeName })
        assertEquals(listOf("臺北車站(忠孝)", "捷運公館站", "西門市場"), blankRes.stops.map { it.stopNameZh })
    }

    @Test
    fun liveStreamAccumulatorAndPersistBuffer_trackAndCoalesceDirtyKeysAccurately() {
        val route307 = BusRouteMeta(101, 1010, "307", "307", "307", "撫遠街", "板橋前站", "臺北客運")
        val routesById = mapOf(101 to route307)
        val routesByPath = mapOf(1010 to route307)
        val accumulator = LiveStreamAccumulator()
        val buffer = com.example.taipeibus.data.PendingLivePersistBuffer()

        val t0 = 1_000_000L
        val cachedStation = YouBikeStation(
            stationNo = "500101001",
            areaCode = YouBikeStation.AREA_CODE_TAIPEI,
            nameTw = "捷運科技大樓站",
            districtTw = "大安區",
            addressTw = "復興南路二段",
            status = 1,
            totalSpaces = 28,
            availableBikes = 10,
            ordinaryBikes = 8,
            electricBikes = 2,
            emptySpaces = 18,
            forbiddenSpaces = 0,
            latitude = 25.02605,
            longitude = 121.5436,
            updatedAt = "2026-11-02 21:00:00",
        )
        val cachedStation2 = cachedStation.copy(stationNo = "500101002", availableBikes = 5, ordinaryBikes = 5, electricBikes = 0, emptySpaces = 23)
        val cachedBus = BusInfo(
            busId = "STALE-1",
            routeId = "101",
            mainRouteId = 101,
            pathAttributeId = 1010,
            routeName = "307",
            subRouteName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
            goBack = "0",
            longitude = 121.52,
            latitude = 25.04,
            speed = 20,
            azimuth = 90f,
            carType = "1",
            dutyStatus = "1",
            busStatus = "0",
            dataTime = "2026-11-02 21:00:00",
        )

        accumulator.hydrateFromCache(
            buses = listOf(cachedBus),
            youBikeStations = listOf(cachedStation, cachedStation2),
            routeActiveCounts = mapOf(101 to RouteActiveCountInfo(101, goCount = 10, backCount = 8)),
            busUpdateTime = "2026-11-02 21:00:00",
            totalActiveBuses = 1000,
            nowMs = t0,
        )

        // Idempotent catalog merge must report youBikeChanged = false
        val idempotentMerge = accumulator.mergeYouBikeCatalog(listOf(cachedStation, cachedStation2))
        assertFalse(idempotentMerge.youBikeChanged)

        // Delta 1: upsert BUS-A, unchanged availability for 500101001, changed availability for 500101002, route count update
        val d1 = accumulator.apply(
            message = ServerMessage(
                delta = LiveDelta(
                    base_revision = 0L,
                    revision = 1L,
                    bus_upserts = listOf(
                        BusRecord(bus_id = "BUS-A", main_route_id = 101, path_attribute_id = 1010, lat_e6 = CoordPacker.toE6(25.04), lon_e6 = CoordPacker.toE6(121.52)),
                    ),
                    youbike_availability_upserts = listOf(
                        // Identical to cachedStation -> must NOT be marked dirty
                        YouBikeAvailabilityRecord(
                            station_no = "500101001",
                            status = 1,
                            available_bikes = 10,
                            ordinary_bikes = 8,
                            electric_bikes = 2,
                            empty_spaces = 18,
                            forbidden_spaces = 0,
                            updated_at = "2026-11-02 21:00:00",
                        ),
                        // Changed -> MUST be marked availability-dirty
                        YouBikeAvailabilityRecord(
                            station_no = "500101002",
                            status = 1,
                            available_bikes = 6,
                            ordinary_bikes = 6,
                            electric_bikes = 0,
                            empty_spaces = 22,
                            forbidden_spaces = 0,
                            updated_at = "2026-11-02 21:01:00",
                        ),
                    ),
                    route_active_counts = listOf(
                        RouteActiveCount(main_route_id = 101, go_count = 11, back_count = 8),
                    ),
                ),
            ),
            routesById = routesById,
            routesByPathAttr = routesByPath,
            retainCache = true,
            nowMs = t0 + 10_000L,
        )!!
        assertEquals(setOf("BUS-A"), d1.dirtyDelta.busUpsertIds)
        assertEquals(emptySet<String>(), d1.dirtyDelta.busRemovedIds)
        assertEquals(setOf("500101002"), d1.dirtyDelta.youBikeAvailabilityUpsertNos)
        assertEquals(emptySet<String>(), d1.dirtyDelta.youBikeFullUpsertNos)
        assertEquals(setOf(101), d1.dirtyDelta.routeCountUpsertIds)
        buffer.record(d1.dirtyDelta)

        // Delta 2 (>180s later): remove BUS-A, upsert BUS-B (also prunes STALE-1), remove route 101 count
        val d2 = accumulator.apply(
            message = ServerMessage(
                delta = LiveDelta(
                    base_revision = 1L,
                    revision = 2L,
                    bus_upserts = listOf(
                        BusRecord(bus_id = "BUS-B", main_route_id = 101, path_attribute_id = 1010, lat_e6 = CoordPacker.toE6(25.05), lon_e6 = CoordPacker.toE6(121.53)),
                    ),
                    bus_removals = listOf("BUS-A"),
                    route_active_counts = listOf(
                        RouteActiveCount(main_route_id = 101, go_count = 0, back_count = 0, other_count = 0),
                    ),
                ),
            ),
            routesById = routesById,
            routesByPathAttr = routesByPath,
            retainCache = true,
            nowMs = t0 + LiveStreamAccumulator.STALE_BUS_TTL_MS + 5_000L,
        )!!
        assertEquals(setOf("BUS-B"), d2.dirtyDelta.busUpsertIds)
        assertEquals(setOf("BUS-A", "STALE-1"), d2.dirtyDelta.busRemovedIds)
        assertEquals(setOf(101), d2.dirtyDelta.routeCountRemovedIds)
        buffer.record(d2.dirtyDelta)

        // Coalesced drain: BUS-A was upserted in d1 then removed in d2 -> only in busRemovedIds
        assertTrue(buffer.hasPendingChanges())
        val drained = buffer.drain()
        assertFalse(buffer.hasPendingChanges())
        assertFalse(drained.fullBusReplace)
        assertEquals(setOf("BUS-B"), drained.busUpsertIds)
        assertEquals(setOf("BUS-A", "STALE-1"), drained.busRemovedIds)
        assertEquals(setOf("500101002"), drained.youBikeAvailabilityUpsertNos)
        assertEquals(emptySet<Int>(), drained.routeCountUpsertIds)
        assertEquals(setOf(101), drained.routeCountRemovedIds)
    }

    @Test
    fun cameraViewport_spatialCoverageIgnoresZoomInShrinkWhileFullCoveragePrunes() {
        val wideBuilt = CameraViewport(
            minLat = 25.00,
            maxLat = 25.10,
            minLon = 121.48,
            maxLon = 121.58,
            zoom = 13.8,
        )
        // Zoomed way in (>7x area reduction) strictly inside wideBuilt
        val zoomedIn = CameraViewport(
            minLat = 25.04,
            maxLat = 25.06,
            minLon = 121.52,
            maxLon = 121.54,
            zoom = 16.0,
        )
        assertTrue(zoomedIn.isSpatiallyCoveredBy(wideBuilt))
        assertFalse(zoomedIn.isCoveredBy(wideBuilt))
        assertTrue(zoomedIn.isYouBikeSpatiallyCoveredBy(wideBuilt))
        assertFalse(zoomedIn.isYouBikeCoveredBy(wideBuilt))

        // Panning past overscan safety margin still triggers spatial rebuild
        val pannedFar = wideBuilt.copy(minLat = 25.12, maxLat = 25.22)
        assertFalse(pannedFar.isSpatiallyCoveredBy(wideBuilt))
        assertFalse(pannedFar.isYouBikeSpatiallyCoveredBy(wideBuilt))

        // Zoom-in shrink deferred during active gesture in ViewportFilterHelper
        val padded = ViewportFilterHelper.computePaddedBBox(wideBuilt)
        assertFalse(
            ViewportFilterHelper.needsFilterUpdateForViewport(
                viewport = zoomedIn,
                lastSentPaddedBBox = padded,
                lastSentZoom = 13.5,
                deferShrinkUpdates = true,
            ),
        )
        assertTrue(
            ViewportFilterHelper.needsFilterUpdateForViewport(
                viewport = zoomedIn,
                lastSentPaddedBBox = padded,
                lastSentZoom = 13.5,
                deferShrinkUpdates = false,
            ),
        )
    }

    @Test
    fun busPoseInterpolator_skipsMultiFrameAnimationWhileCameraGestureIsActive() {
        var rebuildCount = 0
        var deferredCount = 0
        val interpolator = BusPoseInterpolator(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            onRebuildRequested = { rebuildCount++ },
        )
        val viewport = CameraViewport(
            minLat = 25.02,
            maxLat = 25.08,
            minLon = 121.49,
            maxLon = 121.55,
            zoom = 15.0,
        )
        val busT0 = BusInfo(
            busId = "EAA-901",
            routeId = "101",
            mainRouteId = 101,
            pathAttributeId = 1010,
            routeName = "307",
            subRouteName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
            goBack = "0",
            latitude = 25.0460,
            longitude = 121.5170,
            speed = 20,
            azimuth = 90f,
            carType = "1",
            dutyStatus = "1",
            busStatus = "0",
            dataTime = "2026-11-02 21:00:00",
        )
        // Initial snapshot hydrates tracks and triggers 1 rebuild
        interpolator.animateBusPosesToNewSnapshot(
            newBuses = listOf(busT0),
            selectedBusId = null,
            followingBusIdProvider = { null },
            pinnedBusIds = emptySet(),
            activeLineKey = null,
            isBusEnabledProvider = { true },
            isAppInForegroundProvider = { true },
            cameraViewportProvider = { viewport },
            isCameraMovingProvider = { false },
        )
        assertEquals(1, rebuildCount)

        // Second snapshot arrives while camera gesture is active: snaps targets in memory,
        // does not launch 30fps loop, and notifies onDeferredDuringCameraMove instead of rebuild
        val busT1 = busT0.copy(latitude = 25.0475, longitude = 121.5190)
        interpolator.animateBusPosesToNewSnapshot(
            newBuses = listOf(busT1),
            selectedBusId = null,
            followingBusIdProvider = { null },
            pinnedBusIds = emptySet(),
            activeLineKey = null,
            isBusEnabledProvider = { true },
            isAppInForegroundProvider = { true },
            cameraViewportProvider = { viewport },
            isCameraMovingProvider = { true },
            onDeferredDuringCameraMove = { deferredCount++ },
        )
        assertEquals(1, rebuildCount)
        assertEquals(1, deferredCount)
        assertFalse(interpolator.isBusAnimatingFlow.value)
        val track = interpolator.poseTracks["EAA-901"]!!
        assertEquals(25.0475, track.currentLat, 1e-6)
        assertEquals(121.5190, track.currentLon, 1e-6)
    }

    @Test
    fun youBikeStaticTemplates_exhaustivelyCoverAllStatesAndSerializeSdfCounts() {
        val validIdsLight = buildSet {
            for ((tier, ring) in YouBikeStation.VALID_TEMPLATE_TIER_PAIRS) {
                val maxElc = if (ring == 0) 0 else 2
                for (elc in 0..maxElc) {
                    for (sel in booleanArrayOf(false, true)) {
                        add(
                            YouBikeStation.formatTemplateImageId(
                                isDarkTheme = false,
                                colorTierIndex = tier.tierIndex,
                                spaceRingTierIndex = ring,
                                electricPillTierIndex = elc,
                                selected = sel,
                            ),
                        )
                    }
                }
            }
        }
        assertEquals(50, validIdsLight.size)

        val statuses = intArrayOf(0, 1, 2)
        val counts = intArrayOf(-1, 0, 1, 3, 4, 9, 10, 99, 120)
        for (status in statuses) {
            for (ord in counts) {
                for (spc in counts) {
                    for (elc in counts) {
                        val st = YouBikeStation(
                            stationNo = "500100001",
                            areaCode = YouBikeStation.AREA_CODE_TAIPEI,
                            nameTw = "測試站",
                            districtTw = "大安區",
                            addressTw = "測試路",
                            status = status,
                            totalSpaces = 40,
                            availableBikes = (ord + elc).coerceAtLeast(0),
                            ordinaryBikes = ord,
                            electricBikes = elc,
                            emptySpaces = spc,
                            forbiddenSpaces = 0,
                            latitude = 25.04,
                            longitude = 121.52,
                            updatedAt = "2026-11-02 21:00:00",
                        )
                        assertTrue(
                            "Missing unselected template for status=$status ord=$ord spc=$spc elc=$elc",
                            validIdsLight.contains(st.templateImageId(selected = false, isDarkTheme = false)),
                        )
                        assertTrue(
                            "Missing selected template for status=$status ord=$ord spc=$spc elc=$elc",
                            validIdsLight.contains(st.templateImageId(selected = true, isDarkTheme = false)),
                        )
                    }
                }
            }
        }

        val activeStation = YouBikeStation(
            stationNo = "500101001",
            areaCode = YouBikeStation.AREA_CODE_TAIPEI,
            nameTw = "捷運科技大樓站",
            districtTw = "大安區",
            addressTw = "復興南路二段",
            status = 1,
            totalSpaces = 30,
            availableBikes = 17,
            ordinaryBikes = 5,
            electricBikes = 12,
            emptySpaces = 2,
            forbiddenSpaces = 0,
            latitude = 25.026,
            longitude = 121.543,
            updatedAt = "2026-11-02 21:00:00",
        )
        val inactiveStation = activeStation.copy(stationNo = "500101002", status = 2)
        val (json, _) = GeoJsonSerializer.buildYouBikeGeoJsonForViewport(
            stations = listOf(activeStation, inactiveStation),
            selectedStationNo = "500101001",
            isDarkTheme = true,
            viewport = null,
        )
        val features = FeatureCollection.fromJson(json).features()!!
        assertEquals(2, features.size)
        val fActive = features[0]
        assertEquals(
            activeStation.templateImageId(selected = true, isDarkTheme = true),
            fActive.getStringProperty(GeoJsonSerializer.PROP_YB_ICON),
        )
        assertEquals("5", fActive.getStringProperty(GeoJsonSerializer.PROP_YB_ORD))
        assertEquals("2", fActive.getStringProperty(GeoJsonSerializer.PROP_YB_SPC))
        assertEquals("12", fActive.getStringProperty(GeoJsonSerializer.PROP_YB_ELC))
        assertEquals(1, fActive.getNumberProperty(GeoJsonSerializer.PROP_YB_HAS_ELC).toInt())
        assertEquals(1, fActive.getNumberProperty(GeoJsonSerializer.PROP_YB_SELECTED).toInt())

        val fInactive = features[1]
        assertEquals(
            inactiveStation.templateImageId(selected = false, isDarkTheme = true),
            fInactive.getStringProperty(GeoJsonSerializer.PROP_YB_ICON),
        )
        assertEquals("-", fInactive.getStringProperty(GeoJsonSerializer.PROP_YB_ORD))
        assertEquals("-", fInactive.getStringProperty(GeoJsonSerializer.PROP_YB_SPC))
        assertEquals("0", fInactive.getStringProperty(GeoJsonSerializer.PROP_YB_ELC))
        assertEquals(0, fInactive.getNumberProperty(GeoJsonSerializer.PROP_YB_HAS_ELC).toInt())
        assertEquals(0, fInactive.getNumberProperty(GeoJsonSerializer.PROP_YB_SELECTED).toInt())
    }

    @Test
    fun localCacheBlobCompression_roundTripsLargeStaticBundleAndPreservesRawProtobuf() {
        val stopNamesZh = (0 until 6200).map { "雙北測試站牌_$it" }
        val stopNamesEn = (0 until 6200).map { "Greater Taipei Bus Stop $it" }
        val addresses = (0 until 6200).map { "新北市板橋區文化路一段${it}號" }
        val routes = (1..1060).map { idx ->
            RouteMetaRecord(
                id = 10_000 + idx,
                path_attribute_id = 100_000 + idx,
                name_zh = "F$idx",
                name_en = "F$idx",
                path_attribute_name = "F$idx",
                departure_zh = "起站$idx",
                destination_zh = "迄站$idx",
                provider_name = "新北客運",
            )
        }
        val routeStops = (1..1060).map { rIdx ->
            RouteStopsRecord(
                route_id = 10_000 + rIdx,
                stops = (0 until 60).map { sIdx ->
                    val nameIdx = (rIdx * 37 + sIdx) % stopNamesZh.size
                    CompactStopRecord(
                        stop_id = rIdx * 100 + sIdx,
                        seq_no = sIdx,
                        go_back = sIdx / 30,
                        name_zh_idx = nameIdx,
                        name_en_idx = nameIdx,
                        address_idx = nameIdx,
                        lat_e6 = 25_010_000 + (sIdx * 111) + (rIdx % 50),
                        lon_e6 = 121_460_000 + (sIdx * 173) + (rIdx % 70),
                    )
                },
            )
        }
        val stopCatalog = (1 until 6200).map { idx ->
            StopCatalogRecord(
                name_zh_idx = idx,
                name_en_idx = idx,
                address_idx = idx,
                representative_stop_id = idx,
                lat_e6 = 25_010_000 + idx,
                lon_e6 = 121_460_000 + idx,
                route_count = 3,
                sample_route_names = listOf("307", "F623", "橘5"),
            )
        }
        val largeBundle = StaticBundle(
            generated_at_ms = 1_760_000_000_000L,
            routes = routes,
            stop_names_zh = stopNamesZh,
            stop_names_en = stopNamesEn,
            addresses = addresses,
            route_stops = routeStops,
            stop_catalog = stopCatalog,
        )

        val rawBytes = StaticBundle.ADAPTER.encode(largeBundle)
        assertTrue("Expected StaticBundle > 2 MB, was ${rawBytes.size}", rawBytes.size > 2_000_000)
        assertFalse(TaipeiBusLocalCacheDb.isGzipped(rawBytes))

        val compressed = TaipeiBusLocalCacheDb.compressBlobIfBeneficial(rawBytes)
        assertTrue(TaipeiBusLocalCacheDb.isGzipped(compressed))
        assertTrue(
            "Expected GZIP blob < 1.5 MB and < half of raw size (${rawBytes.size}), was ${compressed.size}",
            compressed.size < 1_500_000 && compressed.size * 2 < rawBytes.size,
        )

        val roundTripped = TaipeiBusLocalCacheDb.decompressBlobIfGzipped(compressed)
        assertTrue(roundTripped.contentEquals(rawBytes))
        assertEquals(largeBundle, StaticBundle.ADAPTER.decode(roundTripped))

        // Backward compatibility with legacy uncompressed Protobuf blobs
        assertTrue(TaipeiBusLocalCacheDb.decompressBlobIfGzipped(rawBytes).contentEquals(rawBytes))
    }

    @Test
    fun busSearchEngine_searchesNewTaipeiRoutesAndSharedStops() {
        val routes = listOf(
            BusRouteMeta(
                id = 101,
                pathAttributeId = 1010,
                nameZh = "307",
                nameEn = "307",
                pathAttributeName = "307",
                departureZh = "撫遠街",
                destinationZh = "板橋前站",
                providerName = "臺北客運",
            ),
            BusRouteMeta(
                id = 16906,
                pathAttributeId = 158033,
                nameZh = "F623",
                nameEn = "F623",
                pathAttributeName = "F623",
                departureZh = "三鶯國民運動中心",
                destinationZh = "福慶宮",
                providerName = "三峽區公所",
            ),
            BusRouteMeta(
                id = 16408,
                pathAttributeId = 156001,
                nameZh = "橘5",
                nameEn = "O5",
                pathAttributeName = "橘5",
                departureZh = "板橋",
                destinationZh = "捷運景安站",
                providerName = "臺北客運",
            ),
        )
        val stops = listOf(
            BusStopSearchResult(
                stopNameZh = "板橋公車站",
                stopNameEn = "Banqiao Bus Station",
                representativeStopId = 213893,
                latitude = 25.0145,
                longitude = 121.4637,
                address = "新北市板橋區縣民大道二段",
                routeCount = 12,
                sampleRouteNames = listOf("307", "橘5"),
            ),
        )
        val liveBuses = listOf(
            BusInfo(
                busId = "058-U7",
                routeId = "16906",
                mainRouteId = 16906,
                pathAttributeId = 158033,
                routeName = "F623",
                subRouteName = "F623",
                departureZh = "三鶯國民運動中心",
                destinationZh = "福慶宮",
                providerName = "三峽區公所",
                goBack = "1",
                longitude = 121.5042,
                latitude = 25.0048,
                speed = 24,
                azimuth = 54f,
                carType = "1",
                dutyStatus = "1",
                busStatus = "0",
                dataTime = "2026-12-11 11:30:33",
            ),
        )

        val f623Hit = BusSearchEngine.search(
            query = "f623",
            tab = SearchFilterTab.ALL,
            liveBuses = liveBuses,
            allRoutes = routes,
            allStops = stops,
            pinnedBusIds = emptySet(),
        )
        assertEquals(listOf("F623"), f623Hit.lines.map { it.routeName })
        assertEquals(1, f623Hit.lines.single().activeBusCount)

        val endpointHit = BusSearchEngine.search(
            query = "三鶯",
            tab = SearchFilterTab.ROUTES,
            liveBuses = liveBuses,
            allRoutes = routes,
            allStops = stops,
            pinnedBusIds = emptySet(),
        )
        assertEquals(listOf("F623"), endpointHit.lines.map { it.routeName })

        val orange5Hit = BusSearchEngine.search(
            query = "橘5",
            tab = SearchFilterTab.ROUTES,
            liveBuses = liveBuses,
            allRoutes = routes,
            allStops = stops,
            pinnedBusIds = emptySet(),
        )
        assertEquals(listOf("橘5"), orange5Hit.lines.map { it.routeName })

        val banqiaoHit = BusSearchEngine.search(
            query = "板橋",
            tab = SearchFilterTab.ALL,
            liveBuses = liveBuses,
            allRoutes = routes,
            allStops = stops,
            pinnedBusIds = emptySet(),
        )
        assertEquals(listOf("板橋公車站"), banqiaoHit.stops.map { it.stopNameZh })
        assertTrue(banqiaoHit.lines.any { it.routeName == "橘5" })
    }

    @Test
    fun liveStreamAccumulator_flagsUnknownBusRoutesAndEnrichesAfterStaticSync() {
        val acc = LiveStreamAccumulator()
        val tpMeta = BusRouteMeta(
            id = 101,
            pathAttributeId = 1010,
            nameZh = "307",
            nameEn = "307",
            pathAttributeName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
        )
        val ntMeta = BusRouteMeta(
            id = 10196,
            pathAttributeId = 158514,
            nameZh = "706",
            nameEn = "706",
            pathAttributeName = "706",
            departureZh = "三峽",
            destinationZh = "西門",
            providerName = "臺北客運",
        )

        val initialRoutesById = mapOf(101 to tpMeta)
        val initialRoutesByPathAttr = mapOf(101 to tpMeta, 1010 to tpMeta)

        // 1. Initial snapshot contains a known Taipei bus and an unknown New Taipei bus + route count
        val snapMsg = ServerMessage(
            snapshot = LiveSnapshot(
                revision = 1L,
                bus_update_time = "2026-12-11 12:10:00",
                total_active_buses = 2,
                buses = listOf(
                    BusRecord(
                        bus_id = "EAA-101",
                        main_route_id = 101,
                        path_attribute_id = 1010,
                        go_back = 0,
                        lat_e6 = 25_046_200,
                        lon_e6 = 121_517_500,
                        speed = 20,
                        azimuth_x10 = 900,
                        car_type = 1,
                        duty_status = 1,
                        bus_status = 0,
                    ),
                    BusRecord(
                        bus_id = "103-U7",
                        main_route_id = 10196,
                        path_attribute_id = 158514,
                        route_name_fallback = "",
                        go_back = 0,
                        lat_e6 = 25_010_287,
                        lon_e6 = 121_514_315,
                        speed = 18,
                        azimuth_x10 = 2370,
                        car_type = 1,
                        duty_status = 1,
                        bus_status = 0,
                    ),
                ),
                route_active_counts = listOf(
                    RouteActiveCount(main_route_id = 16906, go_count = 1),
                ),
            ),
        )
        val state1 = acc.apply(snapMsg, initialRoutesById, initialRoutesByPathAttr)!!
        assertTrue(state1.hasUnknownBusRoute)
        assertEquals("307", state1.busesById["EAA-101"]!!.routeName)
        assertEquals("10196", state1.busesById["103-U7"]!!.routeName)

        // 2. Delta with only known Taipei bus clears the flag; unknown RouteActiveCount raises it
        val knownDeltaMsg = ServerMessage(
            delta = LiveDelta(
                base_revision = 1L,
                revision = 2L,
                bus_upserts = listOf(
                    BusRecord(
                        bus_id = "EAA-101",
                        main_route_id = 101,
                        path_attribute_id = 1010,
                        go_back = 0,
                        lat_e6 = 25_046_300,
                        lon_e6 = 121_517_600,
                    ),
                ),
            ),
        )
        val state2 = acc.apply(knownDeltaMsg, initialRoutesById, initialRoutesByPathAttr)!!
        assertFalse(state2.hasUnknownBusRoute)

        val unknownCountDeltaMsg = ServerMessage(
            delta = LiveDelta(
                base_revision = 2L,
                revision = 3L,
                route_active_counts = listOf(
                    RouteActiveCount(main_route_id = 10196, go_count = 2),
                ),
            ),
        )
        val state3 = acc.apply(unknownCountDeltaMsg, initialRoutesById, initialRoutesByPathAttr)!!
        assertTrue(state3.hasUnknownBusRoute)

        // 3. Static bundle sync completes with New Taipei metadata -> existing bus is enriched in place
        val updatedRoutesById = mapOf(101 to tpMeta, 10196 to ntMeta)
        val updatedRoutesByPathAttr = mapOf(
            101 to tpMeta,
            1010 to tpMeta,
            10196 to ntMeta,
            158514 to ntMeta,
        )
        val enriched = acc.enrichBusesWithStaticRoutes(updatedRoutesById, updatedRoutesByPathAttr)!!
        val resolvedBus = enriched.busesById["103-U7"]!!
        assertEquals("706", resolvedBus.routeName)
        assertEquals("三峽", resolvedBus.departureZh)
        assertEquals("西門", resolvedBus.destinationZh)
        assertEquals(setOf("103-U7"), enriched.dirtyDelta.busUpsertIds)

        // 4. Subsequent delta using updated maps no longer flags unknown bus route
        val followUpDelta = ServerMessage(
            delta = LiveDelta(
                base_revision = 3L,
                revision = 4L,
                bus_upserts = listOf(
                    BusRecord(
                        bus_id = "103-U7",
                        main_route_id = 10196,
                        path_attribute_id = 158514,
                        go_back = 0,
                        lat_e6 = 25_011_000,
                        lon_e6 = 121_515_000,
                    ),
                ),
            ),
        )
        val state4 = acc.apply(followUpDelta, updatedRoutesById, updatedRoutesByPathAttr)!!
        assertFalse(state4.hasUnknownBusRoute)
        assertEquals("706", state4.busesById["103-U7"]!!.routeName)
    }

    @Test
    fun protoMapper_decodesStopPresenceAndOccupancyLevels() {
        val route = BusRouteMeta(
            id = 101,
            pathAttributeId = 1010,
            nameZh = "307",
            nameEn = "307",
            pathAttributeName = "307",
            departureZh = "撫遠街",
            destinationZh = "板橋前站",
            providerName = "臺北客運",
        )
        val routesById = mapOf(101 to route)
        val routesByPath = mapOf(1010 to route)

        val unknownBus = ProtoMappers.toBusInfo(
            record = BusRecord(
                bus_id = "UNKNOWN-1",
                main_route_id = 101,
                path_attribute_id = 1010,
                lat_e6 = CoordPacker.toE6(25.0462),
                lon_e6 = CoordPacker.toE6(121.5175),
            ),
            routesById = routesById,
            routesByPathAttr = routesByPath,
        )
        assertNull(unknownBus.stopId)
        assertNull(unknownBus.stopPresence)
        assertNull(unknownBus.occupancyLevel)
        assertNull(unknownBus.passengerCount)

        val comfortableEmptyBus = ProtoMappers.toBusInfo(
            record = BusRecord(
                bus_id = "COMF-0",
                main_route_id = 101,
                path_attribute_id = 1010,
                lat_e6 = CoordPacker.toE6(25.0462),
                lon_e6 = CoordPacker.toE6(121.5175),
                stop_id = 5001,
                car_on_stop = 2,
                occupancy_level = 1,
                passenger_count_plus_one = 1,
            ),
            routesById = routesById,
            routesByPathAttr = routesByPath,
        )
        assertEquals(5001, comfortableEmptyBus.stopId)
        assertEquals(BusStopPresence.AT_STOP, comfortableEmptyBus.stopPresence)
        assertEquals(BusOccupancyLevel.COMFORTABLE, comfortableEmptyBus.occupancyLevel)
        assertEquals(0, comfortableEmptyBus.passengerCount)

        val normalBus = ProtoMappers.toBusInfo(
            record = BusRecord(
                bus_id = "NORM-25",
                main_route_id = 101,
                path_attribute_id = 1010,
                lat_e6 = CoordPacker.toE6(25.0462),
                lon_e6 = CoordPacker.toE6(121.5175),
                stop_id = 5002,
                car_on_stop = 1,
                occupancy_level = 2,
                passenger_count_plus_one = 26,
            ),
            routesById = routesById,
            routesByPathAttr = routesByPath,
        )
        assertEquals(5002, normalBus.stopId)
        assertEquals(BusStopPresence.DEPARTED, normalBus.stopPresence)
        assertEquals(BusOccupancyLevel.NORMAL, normalBus.occupancyLevel)
        assertEquals(25, normalBus.passengerCount)

        val crowdedBus = ProtoMappers.toBusInfo(
            record = BusRecord(
                bus_id = "CROWD-NULL",
                main_route_id = 101,
                path_attribute_id = 1010,
                lat_e6 = CoordPacker.toE6(25.0462),
                lon_e6 = CoordPacker.toE6(121.5175),
                stop_id = 5003,
                car_on_stop = 2,
                occupancy_level = 3,
                passenger_count_plus_one = 0,
            ),
            routesById = routesById,
            routesByPathAttr = routesByPath,
        )
        assertEquals(5003, crowdedBus.stopId)
        assertEquals(BusStopPresence.AT_STOP, crowdedBus.stopPresence)
        assertEquals(BusOccupancyLevel.CROWDED, crowdedBus.occupancyLevel)
        assertNull(crowdedBus.passengerCount)
    }

    @Test
    fun computeRouteStopBusPositions_mapsAtStopBetweenStopsMultipleBusesAndGpsFallback() {
        val stops = listOf(
            BusStop(
                id = 10,
                routeId = 101,
                nameZh = "起點站",
                nameEn = "Start",
                seqNo = 1,
                goBack = "0",
                longitude = 121.5000,
                latitude = 25.0000,
                address = "",
            ),
            BusStop(
                id = 20,
                routeId = 101,
                nameZh = "中繼站",
                nameEn = "Mid",
                seqNo = 2,
                goBack = "0",
                longitude = 121.5040,
                latitude = 25.0000,
                address = "",
            ),
            BusStop(
                id = 30,
                routeId = 101,
                nameZh = "終點站",
                nameEn = "End",
                seqNo = 3,
                goBack = "0",
                longitude = 121.5080,
                latitude = 25.0000,
                address = "",
            ),
        )

        fun bus(
            id: String,
            lat: Double,
            lon: Double,
            goBack: String = "0",
            stopId: Int? = null,
            presence: BusStopPresence? = null,
            occupancy: BusOccupancyLevel? = null,
            dutyStatus: String = "1",
        ) = BusInfo(
            busId = id,
            routeId = "101",
            mainRouteId = 101,
            pathAttributeId = 101,
            routeName = "307",
            subRouteName = "307",
            departureZh = "起點站",
            destinationZh = "終點站",
            providerName = "臺北客運",
            goBack = goBack,
            longitude = lon,
            latitude = lat,
            speed = 20,
            azimuth = 90f,
            carType = "1",
            dutyStatus = dutyStatus,
            busStatus = "0",
            dataTime = "2026-12-11 11:30:00",
            stopId = stopId,
            stopPresence = presence,
            occupancyLevel = occupancy,
        )

        val buses = listOf(
            // Primary event: two buses at stop 1 (highlighted BUS-Z must sort first)
            bus(
                "BUS-A",
                25.0000,
                121.5000,
                stopId = 20,
                presence = BusStopPresence.AT_STOP,
                occupancy = BusOccupancyLevel.COMFORTABLE
            ),
            bus(
                "BUS-Z",
                25.0000,
                121.5000,
                stopId = 20,
                presence = BusStopPresence.AT_STOP,
                occupancy = BusOccupancyLevel.CROWDED
            ),
            // Primary event: departed from stop 0 -> between stops 0 and 1
            bus(
                "BUS-MID-EVT",
                25.0000,
                121.5020,
                stopId = 10,
                presence = BusStopPresence.DEPARTED,
                occupancy = BusOccupancyLevel.NORMAL
            ),
            // Primary event: departed past last stop -> omitted
            bus(
                "BUS-PAST-END",
                25.0000,
                121.5080,
                stopId = 30,
                presence = BusStopPresence.DEPARTED
            ),
            // GPS fallback: very close to stop 0 -> atStop[0]
            bus("BUS-GPS-AT", 25.0001, 121.5000),
            // GPS fallback: midpoint between stop 1 and 2 -> betweenStops[1]
            bus("BUS-GPS-BET", 25.0000, 121.5060),
            // GPS fallback: >500m away -> ignored
            bus("BUS-FAR", 25.0200, 121.5040),
            // Filtered out: opposite direction & ended duty
            bus(
                "BUS-OPP",
                25.0000,
                121.5040,
                goBack = "1",
                stopId = 20,
                presence = BusStopPresence.AT_STOP
            ),
            bus(
                "BUS-OFF",
                25.0000,
                121.5040,
                dutyStatus = "2",
                stopId = 20,
                presence = BusStopPresence.AT_STOP
            ),
        )

        val positions = computeRouteStopBusPositions(
            stops = stops,
            routeBuses = buses,
            lineKey = "101",
            goBack = "0",
            highlightedBusId = "BUS-Z",
        )

        assertTrue(positions.hasAnyBus)
        assertEquals(listOf("BUS-GPS-AT"), positions.atStop[0]?.map { it.busId })
        assertEquals(listOf("BUS-Z", "BUS-A"), positions.atStop[1]?.map { it.busId })
        assertNull(positions.atStop[2])
        assertEquals(listOf("BUS-MID-EVT"), positions.betweenStops[0]?.map { it.busId })
        assertEquals(listOf("BUS-GPS-BET"), positions.betweenStops[1]?.map { it.busId })
        assertNull(positions.betweenStops[2])
    }

    @Test
    fun busSearchEngine_matchesTaipeiTrunkRoutesByOldNumbers() {
        fun meta(id: Int, name: String) = BusRouteMeta(
            id = id,
            pathAttributeId = id * 10,
            nameZh = name,
            nameEn = name,
            pathAttributeName = name,
            departureZh = "起點",
            destinationZh = "終點",
            providerName = "客運",
        )

        val routes = listOf(
            meta(10932, "仁愛幹線"),
            meta(10293, "民生幹線"),
            meta(10416, "232"),
            meta(10417, "忠孝幹線"),
            meta(10251, "南京幹線"),
            meta(10231, "民權幹線"),
            meta(15708, "信義幹線"),
            meta(15334, "北環幹線"),
            meta(10142, "南環幹線"),
            meta(17555, "東環幹線"),
        )

        val res263 = BusSearchEngine.search(
            query = "263",
            tab = SearchFilterTab.ROUTES,
            liveBuses = emptyList(),
            allRoutes = routes,
            pinnedBusIds = emptySet(),
        )
        assertEquals("仁愛幹線", res263.lines.first().routeName)
        assertEquals("263", res263.lines.first().formerRouteNumber)

        val res232 = BusSearchEngine.search(
            query = "232",
            tab = SearchFilterTab.ROUTES,
            liveBuses = emptyList(),
            allRoutes = routes,
            pinnedBusIds = emptySet(),
        )
        assertEquals(listOf("232", "忠孝幹線"), res232.lines.map { it.routeName })
        assertEquals("232副", res232.lines[1].formerRouteNumber)

        val queries = mapOf(
            "518" to "民生幹線",
            "棕9" to "南京幹線",
            "br9" to "南京幹線",
            "紅32" to "民權幹線",
            "620" to "北環幹線",
            "綠1" to "南環幹線",
            "綠16" to "東環幹線",
            "588" to "信義幹線",
            "信義新幹線" to "信義幹線",
        )
        for ((q, expectedName) in queries) {
            val res = BusSearchEngine.search(
                query = q,
                tab = SearchFilterTab.ROUTES,
                liveBuses = emptyList(),
                allRoutes = routes,
                pinnedBusIds = emptySet(),
            )
            assertEquals(
                "Query '$q' should rank $expectedName first",
                expectedName,
                res.lines.first().routeName
            )
        }
    }

    @Test
    fun favoriteGroupsCodec_roundTripsAndComputesBatchPinState() {
        val groups = listOf(
            FavoriteGroup(
                id = "commute",
                name = "上班 \"通勤\" \\ 路線",
                items = listOf(
                    FavoriteItem(
                        type = FavoriteItemType.LINE,
                        key = "10932",
                        label = "仁愛幹線",
                        subtitle = "五福新村 ↔ 南港",
                    ),
                    FavoriteItem(
                        type = FavoriteItemType.BUS,
                        key = "EAA-105",
                        label = "EAA-105",
                        subtitle = "307",
                    ),
                    FavoriteItem(
                        type = FavoriteItemType.STOP,
                        key = "臺北車站",
                        label = "臺北車站",
                        subtitle = "往忠孝東路",
                        stopId = 5001,
                        clusterCode = "A",
                        latitude = 25.0462,
                        longitude = 121.5175,
                    ),
                ),
            ),
        )

        val encoded = FavoriteGroupsCodec.encode(groups)
        val decoded = FavoriteGroupsCodec.decode(encoded)
        assertEquals(groups, decoded)

        val g = decoded.single()
        assertEquals(2, g.pinnableCount)
        assertFalse(g.isFullyPinned(pinnedLineKeys = setOf("10932"), pinnedBusIds = emptySet()))
        assertTrue(
            g.isFullyPinned(
                pinnedLineKeys = setOf("10932"),
                pinnedBusIds = setOf("EAA-105")
            )
        )
    }

    @Test
    fun geoJsonSerializer_buildAllBusStopsGeoJsonForViewport_respectsMinZoomClusterLabelsAndExclusion() {
        val clusters = listOf(
            MapBusStopCluster(
                stopNameZh = "臺北車站",
                clusterCode = "A",
                hasMultipleClusters = true,
                representativeStopId = 1001,
                latitude = 25.0462,
                longitude = 121.5175,
            ),
            MapBusStopCluster(
                stopNameZh = "臺北車站",
                clusterCode = "B",
                hasMultipleClusters = true,
                representativeStopId = 1002,
                latitude = 25.0458,
                longitude = 121.5180,
            ),
            MapBusStopCluster(
                stopNameZh = "館前路",
                clusterCode = "A",
                hasMultipleClusters = false,
                representativeStopId = 2001,
                latitude = 25.0450,
                longitude = 121.5150,
            ),
        )

        val lowZoomVp = CameraViewport(25.03, 25.06, 121.50, 121.54, zoom = 14.2)
        assertEquals(
            GeoJsonSerializer.EMPTY_FEATURE_COLLECTION_JSON,
            GeoJsonSerializer.buildAllBusStopsGeoJsonForViewport(clusters, null, lowZoomVp),
        )

        val highZoomVp = CameraViewport(25.04, 25.05, 121.51, 121.525, zoom = 15.5)
        val fcAll = FeatureCollection.fromJson(
            GeoJsonSerializer.buildAllBusStopsGeoJsonForViewport(clusters, null, highZoomVp),
        )
        assertEquals(3, fcAll.features()?.size)
        val labels =
            fcAll.features()!!.map { it.getStringProperty(GeoJsonSerializer.PROP_STOP_LABEL) }
        assertTrue(labels.contains("A · 臺北車站"))
        assertTrue(labels.contains("B · 臺北車站"))
        assertTrue(labels.contains("館前路"))

        val fcExcluded = FeatureCollection.fromJson(
            GeoJsonSerializer.buildAllBusStopsGeoJsonForViewport(clusters, "臺北車站", highZoomVp),
        )
        assertEquals(1, fcExcluded.features()?.size)
        assertEquals(
            "館前路",
            fcExcluded.features()!!.single().getStringProperty(GeoJsonSerializer.PROP_STOP_NAME),
        )
    }

    @Test
    fun protoMappers_decodesNonTaipeiYouBikeAreasAndCityNames() {
        val taichung = ProtoMappers.toYouBikeStation(
            YouBikeRecord(
                station_no = "500601001",
                area_code_num = 1,
                name_tw = "臺中車站",
                district_tw = "中區",
                address_tw = "臺灣大道一段",
                status = 1,
                total_spaces = 20,
                available_bikes = 10,
                ordinary_bikes = 8,
                electric_bikes = 2,
                empty_spaces = 10,
                forbidden_spaces = 0,
                lat_e6 = CoordPacker.toE6(24.13785),
                lon_e6 = CoordPacker.toE6(120.68337),
                updated_at = "2026-11-02 21:49:32",
            ),
        )
        assertEquals("01", taichung.areaCode)
        assertEquals("臺中市", taichung.cityNameTwNonComposable())

        val kaohsiung = ProtoMappers.toYouBikeStation(
            YouBikeRecord(
                station_no = "501202001",
                area_code_num = 18,
                name_tw = "捷運美麗島站",
                district_tw = "新興區",
                address_tw = "中山一路",
                status = 1,
                total_spaces = 40,
                available_bikes = 15,
                ordinary_bikes = 10,
                electric_bikes = 5,
                empty_spaces = 25,
                forbidden_spaces = 0,
                lat_e6 = CoordPacker.toE6(22.63139),
                lon_e6 = CoordPacker.toE6(120.30195),
                updated_at = "2026-11-02 21:49:36",
            ),
        )
        assertEquals("12", kaohsiung.areaCode)
        assertEquals("高雄市", kaohsiung.cityNameTwNonComposable())
    }

    @Test
    fun mapTileNetworkConfig_enforcesTaiwanTileBoundsAndRewritesTileJson() {
        val (tpX, tpY) = TaiwanMapBounds.lonLatToTileXY(121.5175, 25.0462, 13)
        val (khX, khY) = TaiwanMapBounds.lonLatToTileXY(120.3014, 22.6273, 13)
        val (tkX, tkY) = TaiwanMapBounds.lonLatToTileXY(139.6503, 35.6762, 13)

        assertTrue(MapTileNetworkConfig.isAllowedMapTileUrl("https://tiles.openfreemap.org/planet/20261227/13/$tpX/$tpY.pbf"))
        assertTrue(MapTileNetworkConfig.isAllowedMapTileUrl("https://tiles.openfreemap.org/planet/20261227/13/$khX/$khY.pbf"))
        assertFalse(MapTileNetworkConfig.isAllowedMapTileUrl("https://tiles.openfreemap.org/planet/20261227/13/$tkX/$tkY.pbf"))
        assertTrue(MapTileNetworkConfig.isAllowedMapTileUrl("https://tiles.openfreemap.org/fonts/Noto%20Sans%20Regular/0-255.pbf"))
        assertTrue(MapTileNetworkConfig.isAllowedMapTileUrl("https://tiles.openfreemap.org/planet"))

        val rewritten = MapTileNetworkConfig.rewriteTileJsonBoundsToTaiwan(
            """{"tilejson":"3.0.0","bounds":[-180,-85,180,85],"tiles":["https://tiles.openfreemap.org/planet/v1/{z}/{x}/{y}.pbf"]}""",
        )
        assertTrue(rewritten.contains("\"bounds\":[118.15,21.8,122.15,26.45]"))
    }

    @Test
    fun appUpdateHelpers_compareVersionsExtractShaAndParseReleaseJson() {
        assertTrue(AppVersionComparator.isNewerVersion("1.0.15", "v1.0.16"))
        assertTrue(AppVersionComparator.isNewerVersion("1.0", "1.0.1"))
        assertFalse(AppVersionComparator.isNewerVersion("1.0.15", "v1.0.15"))
        assertFalse(AppVersionComparator.isNewerVersion("1.1.0", "v1.0.99"))
        assertFalse(AppVersionComparator.isNewerVersion("Web", "v1.0.15"))

        val sampleSha = "cffd3e98f1598ddef3a36de0baa7fab3db7098777ccfc696d857dac52d307263"
        val body = """
            ## Build Info
            - **SHA-256:** `$sampleSha`
        """.trimIndent()
        assertEquals(sampleSha, ReleaseSha256Parser.extractSha256(body))

        val releaseJson = """
            {
              "tag_name": "v1.0.20",
              "name": "TaipeiBus v1.0.20",
              "html_url": "https://github.com/CoinVeil4065852/TaipeiBus/releases/tag/v1.0.20",
              "body": "## Build Info\n- **SHA-256:** `$sampleSha`",
              "assets": [
                {
                  "name": "TaipeiBus-v1.0.20-x86_64.apk",
                  "size": 1000,
                  "browser_download_url": "https://example.com/x86_64.apk"
                },
                {
                  "name": "TaipeiBus-v1.0.20-arm64-v8a.apk",
                  "size": 48972590,
                  "browser_download_url": "https://example.com/arm64.apk"
                }
              ]
            }
        """.trimIndent()

        val update = AndroidPlatformAppUpdater.parseGitHubReleaseJson(
            json = releaseJson,
            currentVersionName = "1.0.15",
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
        )
        assertTrue(update is AppUpdateCheckResult.UpdateAvailable)
        val info = (update as AppUpdateCheckResult.UpdateAvailable).info
        assertEquals("v1.0.20", info.tagName)
        assertEquals("1.0.20", info.versionName)
        assertEquals("TaipeiBus-v1.0.20-arm64-v8a.apk", info.apkAssetName)
        assertEquals("https://example.com/arm64.apk", info.apkDownloadUrl)
        assertEquals(48972590L, info.apkSizeBytes)
        assertEquals(sampleSha, info.expectedSha256)

        val upToDate = AndroidPlatformAppUpdater.parseGitHubReleaseJson(
            json = releaseJson,
            currentVersionName = "1.0.20",
            supportedAbis = listOf("arm64-v8a"),
        )
        assertTrue(upToDate is AppUpdateCheckResult.UpToDate)
    }

    @Test
    fun repository_manifestSyncDownloadsOnlyChangedDatasets() = runBlocking {
        val sampleBundle = StaticBundle(
            routes = listOf(RouteMetaRecord(id = 101, path_attribute_id = 1010, name_zh = "307")),
        )
        val bundleBytes = StaticBundle.ADAPTER.encode(sampleBundle)
        val sampleShapes = BatchRouteShapesResponse(
            routes = listOf(
                RouteShapeResponse(
                    route_id = 101,
                    shapes = listOf(
                        SubRouteShape(
                            sub_route_id = 1010,
                            go_back = 0,
                            polylines = listOf(
                                CoordPacker.encodePolyline(
                                    listOf(
                                        25.04 to 121.51,
                                        25.05 to 121.52
                                    )
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val shapesBytes = BatchRouteShapesResponse.ADAPTER.encode(sampleShapes)
        val sampleYb = YouBikeStaticCatalog(
            districts = listOf("", "大安區"),
            stations = listOf(
                YouBikeStaticRecord(
                    station_no = "500101001",
                    area_code_num = 0,
                    name_tw = "捷運科技大樓站",
                    district_idx = 1,
                    address_tw = "復興南路二段",
                    total_spaces = 28,
                    lat_e6 = CoordPacker.toE6(25.02605),
                    lon_e6 = CoordPacker.toE6(121.5436),
                ),
            ),
        )
        val ybBytes = YouBikeStaticCatalog.ADAPTER.encode(sampleYb)

        var manifest = StaticManifest(
            bundle_etag = "\"b1\"",
            shapes_etag = "\"s1\"",
            youbike_etag = "\"y1\"",
        )
        val requestedPaths = mutableListOf<String>()
        val fakeHttp = object : PlatformHttpClient {
            override suspend fun getBytes(
                path: String,
                ifNoneMatch: String?,
                queryParams: Map<String, String>,
            ): HttpByteResponse {
                requestedPaths.add(path)
                return when (path) {
                    "/v1/static/manifest" -> HttpByteResponse(
                        200,
                        null,
                        StaticManifest.ADAPTER.encode(manifest)
                    )

                    "/v1/static/bundle" -> HttpByteResponse(200, manifest.bundle_etag, bundleBytes)
                    "/v1/static/shapes" -> HttpByteResponse(200, manifest.shapes_etag, shapesBytes)
                    "/v1/static/youbike" -> HttpByteResponse(200, manifest.youbike_etag, ybBytes)
                    else -> HttpByteResponse(404, null, null)
                }
            }
        }
        val fakeCache = InMemoryLocalCacheStore()
        val repo = TaipeiBusRepository(fakeHttp, fakeCache)
        try {
            // First sync downloads manifest + all 3 datasets
            assertTrue(repo.syncAllStaticDatasetsIfChanged(forceCheck = true))
            assertEquals(
                listOf(
                    "/v1/static/manifest",
                    "/v1/static/bundle",
                    "/v1/static/shapes",
                    "/v1/static/youbike"
                ),
                requestedPaths,
            )
            assertNotNull(fakeCache.getRouteShape(101))

            // Second forced manifest check with identical ETags downloads zero dataset payloads
            requestedPaths.clear()
            assertTrue(repo.syncAllStaticDatasetsIfChanged(forceCheck = true))
            assertEquals(listOf("/v1/static/manifest"), requestedPaths)

            // When only shapes ETag changes, only /v1/static/shapes is re-downloaded
            manifest = manifest.copy(shapes_etag = "\"s2\"")
            requestedPaths.clear()
            assertTrue(repo.syncAllStaticDatasetsIfChanged(forceCheck = true))
            assertEquals(listOf("/v1/static/manifest", "/v1/static/shapes"), requestedPaths)
        } finally {
            repo.close()
        }
    }

    @Test
    fun buildLast7DaysOptions_producesAll7And7TaipeiCalendarDays() {
        val nowMs = TaipeiTimeUtils.parseTaipeiDataTimeMillis("2027-01-01 23:45:00")!!
        val options = buildLast7DaysOptions(nowMs, "近 7 天", "今天", "昨天")
        assertEquals(8, options.size)
        assertEquals("近 7 天", options[0].label)
        assertEquals("今天 (01/01)", options[1].label)
        assertEquals("昨天 (12/31)", options[2].label)
        assertEquals("12/26", options[7].label)
        assertNull(options[0].toMs)
        assertNull(options[1].toMs)
        assertNotNull(options[2].toMs)
        assertEquals(
            TaipeiTimeUtils.parseTaipeiDataTimeMillis("2026-12-26 00:00:00"),
            options[0].fromMs,
        )
    }

    @Test
    fun buildArrivalHistoryDayOptions_supports10WeeksRetention() {
        val nowMs = TaipeiTimeUtils.parseTaipeiDataTimeMillis("2027-01-01 23:45:00")!!
        val options = buildArrivalHistoryDayOptions(
            nowEpochMs = nowMs,
            retentionDays = 70,
            allRangeLabel = "近 10 週",
            last7DaysLabel = "近 7 天",
            todayLabel = "今天",
            yesterdayLabel = "昨天",
        )
        assertEquals(72, options.size)
        assertEquals("近 10 週", options[0].label)
        assertEquals("近 7 天", options[1].label)
        assertEquals("今天 (01/01)", options[2].label)
        assertEquals("昨天 (12/31)", options[3].label)
        assertNull(options[0].toMs)
        assertNull(options[1].toMs)
        assertNull(options[2].toMs)
        assertNotNull(options[3].toMs)
        val todayStart = TaipeiTimeUtils.taipeiDayStartMillis(nowMs)
        assertEquals(todayStart - 69L * 86_400_000L, options[0].fromMs)
        assertEquals(todayStart - 69L * 86_400_000L, options.last().fromMs)
    }
}

private class InMemoryLocalCacheStore : PlatformLocalCacheStore {
    private val blobs = HashMap<String, CachedBlobRecord>()
    private val shapes = HashMap<Int, CachedBlobRecord>()
    private var ybStations: List<YouBikeStation> = emptyList()

    override suspend fun getBlob(key: String): CachedBlobRecord? = blobs[key]
    override suspend fun putBlob(key: String, bytes: ByteArray, etag: String, updatedAtMs: Long) {
        blobs[key] = CachedBlobRecord(bytes, etag, updatedAtMs)
    }

    override suspend fun touchBlobTimestamp(key: String, updatedAtMs: Long) {
        blobs[key]?.let { blobs[key] = it.copy(updatedAtMs = updatedAtMs) }
    }

    override suspend fun loadLiveMetadata(): CachedLiveMetadata = CachedLiveMetadata("", 0)
    override suspend fun saveLiveMetadata(busUpdateTime: String, totalActiveBuses: Int) = Unit
    override suspend fun getRouteShape(routeId: Int): CachedBlobRecord? = shapes[routeId]
    override suspend fun getRouteShapesBatch(routeIds: Collection<Int>): Map<Int, CachedBlobRecord> =
        routeIds.mapNotNull { id -> shapes[id]?.let { id to it } }.toMap()

    override suspend fun putRouteShape(
        routeId: Int,
        bytes: ByteArray,
        etag: String,
        updatedAtMs: Long
    ) {
        shapes[routeId] = CachedBlobRecord(bytes, etag, updatedAtMs)
    }

    override suspend fun touchRouteShapeTimestamp(routeId: Int, updatedAtMs: Long) {
        shapes[routeId]?.let { shapes[routeId] = it.copy(updatedAtMs = updatedAtMs) }
    }

    override suspend fun putRouteShapesBatch(
        entries: List<Triple<Int, ByteArray, String>>,
        updatedAtMs: Long
    ) {
        for ((id, bytes, etag) in entries) {
            shapes[id] = CachedBlobRecord(bytes, etag, updatedAtMs)
        }
    }

    override suspend fun loadAllYouBikeStations(): List<YouBikeStation> = ybStations
    override suspend fun upsertYouBikeStaticCatalog(
        catalog: YouBikeStaticCatalog,
        nowMs: Long
    ): List<YouBikeStation> {
        val list = catalog.stations.map { rec ->
            YouBikeStation(
                stationNo = rec.station_no,
                areaCode = "00",
                nameTw = rec.name_tw,
                districtTw = catalog.districts.getOrElse(rec.district_idx) { "" },
                addressTw = rec.address_tw,
                status = 1,
                totalSpaces = rec.total_spaces,
                availableBikes = 0,
                ordinaryBikes = 0,
                electricBikes = 0,
                emptySpaces = rec.total_spaces,
                forbiddenSpaces = 0,
                latitude = CoordPacker.fromE6(rec.lat_e6),
                longitude = CoordPacker.fromE6(rec.lon_e6),
                updatedAt = "",
            )
        }
        ybStations = list
        return list
    }

    override suspend fun upsertYouBikeStationsBatch(
        stations: Collection<YouBikeStation>,
        nowMs: Long
    ) = Unit

    override suspend fun applyIncrementalYouBikeChanges(
        fullUpserts: Collection<YouBikeStation>,
        availabilityUpserts: Collection<YouBikeStation>,
        removedStationNos: Collection<String>,
        nowMs: Long,
    ) = Unit

    override suspend fun loadCachedBuses(
        routesById: Map<Int, BusRouteMeta>,
        routesByPathAttr: Map<Int, BusRouteMeta>,
    ): List<BusInfo> = emptyList()

    override suspend fun replaceCachedBuses(buses: Collection<BusInfo>, nowMs: Long) = Unit
    override suspend fun applyIncrementalBusChanges(
        upserts: Collection<BusInfo>,
        removedBusIds: Collection<String>,
        nowMs: Long,
    ) = Unit

    override suspend fun loadRouteActiveCounts(): Map<Int, RouteActiveCountInfo> = emptyMap()
    override suspend fun replaceRouteActiveCounts(counts: Map<Int, RouteActiveCountInfo>) = Unit
    override suspend fun applyIncrementalRouteActiveCountChanges(
        upserts: Collection<RouteActiveCountInfo>,
        removedRouteIds: Collection<Int>,
    ) = Unit

    override fun close() = Unit
}
