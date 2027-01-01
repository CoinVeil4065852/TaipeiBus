package com.example.taipeibus.shared

import com.example.taipeibus.proto.v1.ArrivalBusSuggestion
import com.example.taipeibus.proto.v1.ArrivalHistoryResponse
import com.example.taipeibus.proto.v1.BBox
import com.example.taipeibus.proto.v1.BusArrivalEventRecord
import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.ClientMessage
import com.example.taipeibus.proto.v1.LiveDelta
import com.example.taipeibus.proto.v1.ServerMessage
import com.example.taipeibus.proto.v1.StaticManifest
import com.example.taipeibus.proto.v1.SubscribeFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedEncodingTest {

    @Test
    fun polylineDeltaEncoding_roundTripsWithinOneMicroDegree() {
        val points = listOf(
            25.046251 to 121.517532,
            25.046890 to 121.520105,
            25.033964 to 121.564468,
        )
        val encoded = CoordPacker.encodePolyline(points)
        val decoded = CoordPacker.decodePolyline(encoded) { lat, lon -> lat to lon }
        assertEquals(points.size, decoded.size)
        for (i in points.indices) {
            assertEquals(points[i].first, decoded[i].first, 1e-6)
            assertEquals(points[i].second, decoded[i].second, 1e-6)
        }
    }

    @Test
    fun taipeiTimeUtils_roundTripsParseAndFormat() {
        val sample = "2026-11-02 21:27:06"
        val epoch = TaipeiTimeUtils.parseTaipeiDataTimeMillis(sample)
        assertNotNull(epoch)
        assertEquals(sample, TaipeiTimeUtils.formatTaipeiDataTime(epoch))
    }

    @Test
    fun protobufMessages_serializeAndDeserializeCompactly() {
        val clientMsg = ClientMessage(
            subscribe = SubscribeFilter(
                bbox = BBox(
                    min_lat_e6 = CoordPacker.toE6(25.01),
                    min_lon_e6 = CoordPacker.toE6(121.50),
                    max_lat_e6 = CoordPacker.toE6(25.07),
                    max_lon_e6 = CoordPacker.toE6(121.57),
                ),
                zoom_level = 14.5f,
                pinned_route_ids = listOf(101, 202),
                pinned_bus_ids = listOf("EAA-105"),
                watch_stop_ids = listOf(5001, 5002),
                enable_buses = true,
                enable_youbike = true,
                last_revision = 42L,
                include_all_buses = true,
            ),
        )
        val clientBytes = ClientMessage.ADAPTER.encode(clientMsg)
        val decodedClient = ClientMessage.ADAPTER.decode(clientBytes)
        assertEquals(clientMsg, decodedClient)

        val serverMsg = ServerMessage(
            delta = LiveDelta(
                base_revision = 42L,
                revision = 43L,
                server_time_ms = 1_760_000_000_000L,
                bus_update_time = "2026-11-02 21:27:06",
                total_active_buses = 1234,
                bus_upserts = listOf(
                    BusRecord(
                        bus_id = "EAA-105",
                        main_route_id = 101,
                        path_attribute_id = 101,
                        go_back = 0,
                        lat_e6 = CoordPacker.toE6(25.0462),
                        lon_e6 = CoordPacker.toE6(121.5175),
                        speed = 32,
                        azimuth_x10 = 905,
                        car_type = 1,
                        duty_status = 1,
                        bus_status = 0,
                        data_time_epoch_ms = 1_760_000_000_000L,
                    ),
                ),
                bus_removals = listOf("OLD-999"),
            ),
        )
        val serverBytes = ServerMessage.ADAPTER.encode(serverMsg)
        val decodedServer = ServerMessage.ADAPTER.decode(serverBytes)
        assertEquals(serverMsg, decodedServer)
    }

    @Test
    fun taipeiTrunkRouteAliases_coverAll19OfficialRoutesAndScores() {
        val expected = mapOf(
            "仁愛幹線" to "263",
            "民生幹線" to "518",
            "松江新生幹線" to "642",
            "敦化幹線" to "285",
            "內湖幹線" to "287",
            "忠孝幹線" to "232副",
            "信義幹線" to "588",
            "和平幹線" to "15",
            "南京幹線" to "棕9",
            "民權幹線" to "紅32",
            "中山幹線" to "220",
            "羅斯福路幹線" to "236",
            "基隆路幹線" to "650",
            "重慶幹線" to "601",
            "復興幹線" to "74",
            "承德幹線" to "266",
            "北環幹線" to "620",
            "南環幹線" to "綠1",
            "東環幹線" to "綠16",
        )
        assertEquals(19, expected.size)
        for ((routeName, oldNum) in expected) {
            assertEquals(oldNum, TaipeiTrunkRouteAliases.displayFormerRouteLabel(routeName))
            assertEquals(960, TaipeiTrunkRouteAliases.bestAliasMatchScore(routeName, oldNum))
            assertEquals(true, TaipeiTrunkRouteAliases.matchesExactRouteOrAlias(routeName, oldNum))
        }
        // Secondary alias for 忠孝幹線 ("232") scores below exact primary (960)
        assertEquals(920, TaipeiTrunkRouteAliases.bestAliasMatchScore("忠孝幹線", "232"))
        assertEquals(true, TaipeiTrunkRouteAliases.matchesExactRouteOrAlias("忠孝幹線", "232"))
        // Prefix & alternate romanizations
        assertEquals(960, TaipeiTrunkRouteAliases.bestAliasMatchScore("南京幹線", "br9"))
        assertEquals(960, TaipeiTrunkRouteAliases.bestAliasMatchScore("民權幹線", "r32"))
        assertEquals(960, TaipeiTrunkRouteAliases.bestAliasMatchScore("信義幹線", "信義新幹線"))
        assertEquals(780, TaipeiTrunkRouteAliases.bestAliasMatchScore("仁愛幹線", "26"))
        assertEquals(0, TaipeiTrunkRouteAliases.bestAliasMatchScore("仁愛幹線", "2"))
        assertEquals(null, TaipeiTrunkRouteAliases.displayFormerRouteLabel("982"))
        assertEquals(true, TaipeiTrunkRouteAliases.matchesExactRouteOrAlias("982", "環狀線先導"))
    }

    @Test
    fun taiwanMapBounds_containsTaiwanAndExcludesOutsidePointsAndTiles() {
        // Inside Taiwan (main island + offshore islands)
        assertTrue(TaiwanMapBounds.contains(25.0462, 121.5175)) // Taipei
        assertTrue(TaiwanMapBounds.contains(22.6273, 120.3014)) // Kaohsiung
        assertTrue(TaiwanMapBounds.contains(23.5712, 119.5793)) // Penghu
        assertTrue(TaiwanMapBounds.contains(24.4493, 118.3767)) // Kinmen
        assertTrue(TaiwanMapBounds.contains(26.1604, 119.9513)) // Matsu

        // Outside Taiwan
        assertFalse(TaiwanMapBounds.contains(35.6762, 139.6503)) // Tokyo
        assertFalse(TaiwanMapBounds.contains(31.2304, 121.4737)) // Shanghai
        assertFalse(TaiwanMapBounds.contains(14.5995, 120.9842)) // Manila

        // Tile bounds checks
        val (tpX, tpY) = TaiwanMapBounds.lonLatToTileXY(121.5175, 25.0462, 13)
        assertTrue(TaiwanMapBounds.isTileWithinTaiwan(13, tpX, tpY))
        val (tkX, tkY) = TaiwanMapBounds.lonLatToTileXY(139.6503, 35.6762, 13)
        assertFalse(TaiwanMapBounds.isTileWithinTaiwan(13, tkX, tkY))
        val (ldX, ldY) = TaiwanMapBounds.lonLatToTileXY(-0.1276, 51.5072, 10)
        assertFalse(TaiwanMapBounds.isTileWithinTaiwan(10, ldX, ldY))

        // Every land sub-box stays strictly inside TaiwanMapBounds
        for (box in TaiwanMapBounds.LAND_SUB_BOXES) {
            assertTrue(box.minLon >= TaiwanMapBounds.MIN_LON)
            assertTrue(box.maxLon <= TaiwanMapBounds.MAX_LON)
            assertTrue(box.minLat >= TaiwanMapBounds.MIN_LAT)
            assertTrue(box.maxLat <= TaiwanMapBounds.MAX_LAT)
        }
    }

    @Test
    fun taiwanYouBikeAreas_roundTripsAll14ActiveHexCodesAndCityNames() {
        val expected = mapOf(
            "00" to (0 to "臺北市"),
            "01" to (1 to "臺中市"),
            "05" to (5 to "新北市"),
            "07" to (7 to "桃園市"),
            "08" to (8 to "嘉義市"),
            "09" to (9 to "新竹市"),
            "0A" to (10 to "苗栗縣"),
            "0B" to (11 to "新竹縣"),
            "10" to (16 to "新竹科學園區"),
            "11" to (17 to "嘉義縣"),
            "12" to (18 to "高雄市"),
            "13" to (19 to "臺南市"),
            "14" to (20 to "屏東縣"),
            "15" to (21 to "臺東縣"),
        )
        assertEquals(14, expected.size)
        for ((code, numAndCity) in expected) {
            val (num, city) = numAndCity
            assertEquals(num, TaiwanYouBikeAreas.encodeAreaCode(code))
            assertEquals(num, TaiwanYouBikeAreas.encodeAreaCode(code.lowercase()))
            assertEquals(code, TaiwanYouBikeAreas.decodeAreaCode(num))
            assertEquals(city, TaiwanYouBikeAreas.cityNameTw(code))
        }
        assertNull(TaiwanYouBikeAreas.encodeAreaCode(""))
        assertNull(TaiwanYouBikeAreas.encodeAreaCode("ZZ"))
        assertNull(TaiwanYouBikeAreas.encodeAreaCode("1FF"))
    }

    @Test
    fun taipeiTimeHelpersAndNewProtos_roundTripAccurately() {
        val sampleMs = TaipeiTimeUtils.parseTaipeiDataTimeMillis("2027-01-01 23:45:12")!!
        val dayStartMs = TaipeiTimeUtils.taipeiDayStartMillis(sampleMs)
        assertEquals("2027-01-01 00:00:00", TaipeiTimeUtils.formatTaipeiDataTime(dayStartMs))
        assertEquals("01/01", TaipeiTimeUtils.formatTaipeiMonthDay(sampleMs))
        assertEquals("01/01 23:45:12", TaipeiTimeUtils.formatTaipeiMonthDayTime(sampleMs))
        assertEquals("EAA105", TaipeiTimeUtils.normalizePlate(" eaa-105 "))
        assertEquals("105U7", TaipeiTimeUtils.normalizePlate("105－u7"))

        val manifest = StaticManifest(
            bundle_etag = "\"abc\"",
            shapes_etag = "\"def\"",
            youbike_etag = "\"ghi\"",
            generated_at_ms = sampleMs,
        )
        assertEquals(
            manifest,
            StaticManifest.ADAPTER.decode(StaticManifest.ADAPTER.encode(manifest))
        )

        val history = ArrivalHistoryResponse(
            server_time_ms = sampleMs,
            retention_days = 7,
            events = listOf(
                BusArrivalEventRecord(
                    id = 42L,
                    bus_id = "EAA-105",
                    route_id = 101,
                    route_name = "307",
                    go_back = 0,
                    stop_id = 5001,
                    stop_name = "臺北車站",
                    arrived_at_ms = sampleMs,
                    occupancy_level = 1,
                    passenger_count_plus_one = 12,
                ),
            ),
            has_more = true,
            next_before_ms = sampleMs,
        )
        assertEquals(
            history,
            ArrivalHistoryResponse.ADAPTER.decode(ArrivalHistoryResponse.ADAPTER.encode(history))
        )

        val suggestion = ArrivalBusSuggestion(
            bus_id = "EAA-105",
            last_route_id = 101,
            last_route_name = "307",
            last_arrived_at_ms = sampleMs,
            arrival_count = 19,
        )
        assertEquals(
            suggestion,
            ArrivalBusSuggestion.ADAPTER.decode(ArrivalBusSuggestion.ADAPTER.encode(suggestion))
        )
    }
}
