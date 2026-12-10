package com.example.taipeibus.shared

import com.example.taipeibus.proto.v1.BBox
import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.ClientMessage
import com.example.taipeibus.proto.v1.LiveDelta
import com.example.taipeibus.proto.v1.ServerMessage
import com.example.taipeibus.proto.v1.SubscribeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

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
        assertEquals(sample, TaipeiTimeUtils.formatTaipeiDataTime(epoch!!))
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
}
