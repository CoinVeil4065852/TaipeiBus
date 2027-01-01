package com.example.taipeibus.data

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.database.sqlite.SQLiteStatement
import com.example.taipeibus.platform.CachedBlobRecord
import com.example.taipeibus.platform.CachedLiveMetadata
import com.example.taipeibus.proto.v1.YouBikeStaticCatalog
import com.example.taipeibus.shared.CoordPacker
import com.example.taipeibus.shared.TaiwanYouBikeAreas
import com.example.taipeibus.shared.TaipeiTimeUtils
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Persistent SQLite offline cache stored in the app's non-evictable `databases/` directory
 * (WAL mode for fast concurrent reads/writes with zero extra dependencies).
 *
 * Persists:
 * - `kv_blobs`: GZIP-compressed Protobuf `StaticBundle`, `YouBikeStaticCatalog`, and their ETags.
 * - `route_shapes`: On-demand `RouteShapeResponse` Protobuf blobs + ETags.
 * - `youbike_stations`: Full ~2,800-station Taipei + New Taipei catalog + last-known availability
 *   counts, indexed by `(lat_e6, lon_e6)` for zero-latency panning and offline browsing.
 * - `cached_buses`: Up to 3,000 recently-seen live buses for instant cold-start and offline fallback.
 * - `route_active_counts`: Citywide per-route Go/Back active bus counts.
 */
class TaipeiBusLocalCacheDb(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION,
) {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    private val blobLock = Any()

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        runCatching { db.rawQuery("PRAGMA synchronous=NORMAL", null).close() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS kv_blobs (
                entry_key TEXT PRIMARY KEY NOT NULL,
                payload BLOB NOT NULL,
                etag TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS meta_kv (
                entry_key TEXT PRIMARY KEY NOT NULL,
                value TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS route_shapes (
                route_id INTEGER PRIMARY KEY NOT NULL,
                payload BLOB NOT NULL,
                etag TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS youbike_stations (
                station_no TEXT PRIMARY KEY NOT NULL,
                area_code_num INTEGER NOT NULL,
                name_tw TEXT NOT NULL,
                district_tw TEXT NOT NULL,
                address_tw TEXT NOT NULL,
                total_spaces INTEGER NOT NULL,
                lat_e6 INTEGER NOT NULL,
                lon_e6 INTEGER NOT NULL,
                status INTEGER NOT NULL,
                available_bikes INTEGER NOT NULL,
                ordinary_bikes INTEGER NOT NULL,
                electric_bikes INTEGER NOT NULL,
                empty_spaces INTEGER NOT NULL,
                forbidden_spaces INTEGER NOT NULL,
                updated_at TEXT NOT NULL,
                availability_saved_at_ms INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS idx_youbike_lat_lon
            ON youbike_stations(lat_e6, lon_e6)
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cached_buses (
                bus_id TEXT PRIMARY KEY NOT NULL,
                main_route_id INTEGER NOT NULL,
                path_attribute_id INTEGER NOT NULL,
                route_name_fallback TEXT NOT NULL,
                go_back INTEGER NOT NULL,
                lat_e6 INTEGER NOT NULL,
                lon_e6 INTEGER NOT NULL,
                speed INTEGER NOT NULL,
                azimuth_x10 INTEGER NOT NULL,
                car_type INTEGER NOT NULL,
                duty_status INTEGER NOT NULL,
                bus_status INTEGER NOT NULL,
                data_time_epoch_ms INTEGER NOT NULL,
                saved_at_ms INTEGER NOT NULL,
                stop_id INTEGER NOT NULL DEFAULT 0,
                car_on_stop INTEGER NOT NULL DEFAULT 0,
                occupancy_level INTEGER NOT NULL DEFAULT 0,
                passenger_count_plus_one INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS route_active_counts (
                main_route_id INTEGER PRIMARY KEY NOT NULL,
                go_count INTEGER NOT NULL,
                back_count INTEGER NOT NULL,
                other_count INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE cached_buses ADD COLUMN stop_id INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE cached_buses ADD COLUMN car_on_stop INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE cached_buses ADD COLUMN occupancy_level INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE cached_buses ADD COLUMN passenger_count_plus_one INTEGER NOT NULL DEFAULT 0")
        }
    }

    // ---- KV Blobs (StaticBundle, YouBikeStaticCatalog) ----

    fun getBlob(key: String): CachedBlobRecord? = synchronized(blobLock) {
        val db = readableDatabase
        var payloadLen = 0
        var etag = ""
        var updatedAtMs = 0L
        db.rawQuery(
            "SELECT length(payload), etag, updated_at_ms FROM kv_blobs WHERE entry_key = ?",
            arrayOf(key),
        ).use { cursor ->
            if (!cursor.moveToFirst()) return@synchronized null
            payloadLen = cursor.getInt(0)
            etag = cursor.getString(1)
            updatedAtMs = cursor.getLong(2)
        }

        val rawBytes = if (payloadLen <= 0) {
            ByteArray(0)
        } else if (payloadLen <= BLOB_DIRECT_READ_THRESHOLD) {
            db.rawQuery(
                "SELECT payload FROM kv_blobs WHERE entry_key = ?",
                arrayOf(key),
            ).use { cursor ->
                if (!cursor.moveToFirst()) return@synchronized null
                cursor.getBlob(0)
            }
        } else {
            val assembled = ByteArray(payloadLen)
            var offset = 0
            while (offset < payloadLen) {
                val chunkLen = minOf(BLOB_CHUNK_SIZE, payloadLen - offset)
                val chunk = db.rawQuery(
                    "SELECT substr(payload, ${offset + 1}, $chunkLen) FROM kv_blobs WHERE entry_key = ?",
                    arrayOf(key),
                ).use { cursor ->
                    if (!cursor.moveToFirst()) null else cursor.getBlob(0)
                }
                if (chunk == null || chunk.isEmpty()) return@synchronized null
                val copyLen = minOf(chunk.size, payloadLen - offset)
                System.arraycopy(chunk, 0, assembled, offset, copyLen)
                offset += copyLen
            }
            assembled
        }

        val decodedBytes = runCatching { decompressBlobIfGzipped(rawBytes) }.getOrNull() ?: return@synchronized null
        return@synchronized CachedBlobRecord(
            bytes = decodedBytes,
            etag = etag,
            updatedAtMs = updatedAtMs,
        )
    }

    fun putBlob(key: String, bytes: ByteArray, etag: String, updatedAtMs: Long) {
        synchronized(blobLock) {
            val storedBytes = compressBlobIfBeneficial(bytes)
            val cv = ContentValues(4).apply {
                put("entry_key", key)
                put("payload", storedBytes)
                put("etag", etag)
                put("updated_at_ms", updatedAtMs)
            }
            writableDatabase.insertWithOnConflict("kv_blobs", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun touchBlobTimestamp(key: String, updatedAtMs: Long) {
        val cv = ContentValues(1).apply {
            put("updated_at_ms", updatedAtMs)
        }
        writableDatabase.update("kv_blobs", cv, "entry_key = ?", arrayOf(key))
    }

    // ---- Metadata KV ----

    fun loadLiveMetadata(): CachedLiveMetadata {
        var updateTime = ""
        var totalActive = 0
        readableDatabase.rawQuery(
            "SELECT entry_key, value FROM meta_kv WHERE entry_key IN (?, ?)",
            arrayOf(META_BUS_UPDATE_TIME, META_TOTAL_ACTIVE_BUSES),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                when (cursor.getString(0)) {
                    META_BUS_UPDATE_TIME -> updateTime = cursor.getString(1)
                    META_TOTAL_ACTIVE_BUSES -> totalActive = cursor.getString(1).toIntOrNull() ?: 0
                }
            }
        }
        return CachedLiveMetadata(updateTime, totalActive)
    }

    fun saveLiveMetadata(busUpdateTime: String, totalActiveBuses: Int) {
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            if (busUpdateTime.isNotBlank()) {
                val cv1 = ContentValues(2).apply {
                    put("entry_key", META_BUS_UPDATE_TIME)
                    put("value", busUpdateTime)
                }
                db.insertWithOnConflict("meta_kv", null, cv1, SQLiteDatabase.CONFLICT_REPLACE)
            }
            if (totalActiveBuses > 0) {
                val cv2 = ContentValues(2).apply {
                    put("entry_key", META_TOTAL_ACTIVE_BUSES)
                    put("value", totalActiveBuses.toString())
                }
                db.insertWithOnConflict("meta_kv", null, cv2, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---- Route Shapes ----

    fun getRouteShape(routeId: Int): CachedBlobRecord? {
        return readableDatabase.rawQuery(
            "SELECT payload, etag, updated_at_ms FROM route_shapes WHERE route_id = ?",
            arrayOf(routeId.toString()),
        ).use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            CachedBlobRecord(
                bytes = cursor.getBlob(0),
                etag = cursor.getString(1),
                updatedAtMs = cursor.getLong(2),
            )
        }
    }

    fun getRouteShapesBatch(routeIds: Collection<Int>): Map<Int, CachedBlobRecord> {
        if (routeIds.isEmpty()) return emptyMap()
        val out = HashMap<Int, CachedBlobRecord>(routeIds.size * 4 / 3 + 1)
        val db = readableDatabase
        for (chunk in routeIds.chunked(200)) {
            val placeholders = chunk.joinToString(",") { "?" }
            val args = Array(chunk.size) { chunk[it].toString() }
            db.rawQuery(
                "SELECT route_id, payload, etag, updated_at_ms FROM route_shapes WHERE route_id IN ($placeholders)",
                args,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    out[cursor.getInt(0)] = CachedBlobRecord(
                        bytes = cursor.getBlob(1),
                        etag = cursor.getString(2),
                        updatedAtMs = cursor.getLong(3),
                    )
                }
            }
        }
        return out
    }

    fun putRouteShape(routeId: Int, bytes: ByteArray, etag: String, updatedAtMs: Long) {
        val cv = ContentValues(4).apply {
            put("route_id", routeId)
            put("payload", bytes)
            put("etag", etag)
            put("updated_at_ms", updatedAtMs)
        }
        writableDatabase.insertWithOnConflict("route_shapes", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun touchRouteShapeTimestamp(routeId: Int, updatedAtMs: Long) {
        val cv = ContentValues(1).apply {
            put("updated_at_ms", updatedAtMs)
        }
        writableDatabase.update("route_shapes", cv, "route_id = ?", arrayOf(routeId.toString()))
    }

    fun putRouteShapesBatch(entries: List<Triple<Int, ByteArray, String>>, updatedAtMs: Long) {
        if (entries.isEmpty()) return
        val db = writableDatabase
        val stmt = db.compileStatement(
            "INSERT OR REPLACE INTO route_shapes(route_id, payload, etag, updated_at_ms) VALUES (?, ?, ?, ?)",
        )
        db.beginTransactionNonExclusive()
        try {
            for ((routeId, bytes, etag) in entries) {
                stmt.clearBindings()
                stmt.bindLong(1, routeId.toLong())
                stmt.bindBlob(2, bytes)
                stmt.bindString(3, etag)
                stmt.bindLong(4, updatedAtMs)
                stmt.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            stmt.close()
        }
    }

    // ---- YouBike Local Station Database ----

    fun loadAllYouBikeStations(): List<YouBikeStation> {
        val out = ArrayList<YouBikeStation>(11000)
        readableDatabase.rawQuery(
            """
            SELECT station_no, area_code_num, name_tw, district_tw, address_tw,
                   total_spaces, lat_e6, lon_e6, status, available_bikes,
                   ordinary_bikes, electric_bikes, empty_spaces, forbidden_spaces, updated_at
            FROM youbike_stations
            """.trimIndent(),
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val areaCode = TaiwanYouBikeAreas.decodeAreaCode(c.getInt(1))
                out.add(
                    YouBikeStation(
                        stationNo = c.getString(0),
                        areaCode = areaCode,
                        nameTw = c.getString(2),
                        districtTw = c.getString(3),
                        addressTw = c.getString(4),
                        totalSpaces = c.getInt(5),
                        latitude = CoordPacker.fromE6(c.getInt(6)),
                        longitude = CoordPacker.fromE6(c.getInt(7)),
                        status = c.getInt(8),
                        availableBikes = c.getInt(9),
                        ordinaryBikes = c.getInt(10),
                        electricBikes = c.getInt(11),
                        emptySpaces = c.getInt(12),
                        forbiddenSpaces = c.getInt(13),
                        updatedAt = c.getString(14),
                    ),
                )
            }
        }
        return out
    }

    /**
     * Merges a synced [YouBikeStaticCatalog] into `youbike_stations` in a single transaction,
     * preserving previously-known live availability counts for existing stations and pruning
     * stations that no longer exist in the catalog.
     */
    fun upsertYouBikeStaticCatalog(catalog: YouBikeStaticCatalog, nowMs: Long): List<YouBikeStation> {
        val existingByNo = HashMap<String, YouBikeStation>(11000)
        for (st in loadAllYouBikeStations()) {
            existingByNo[st.stationNo] = st
        }

        val districts = catalog.districts
        val mergedList = ArrayList<YouBikeStation>(catalog.stations.size)
        val db = writableDatabase
        val stmt = db.compileStatement(
            """
            INSERT OR REPLACE INTO youbike_stations(
                station_no, area_code_num, name_tw, district_tw, address_tw,
                total_spaces, lat_e6, lon_e6, status, available_bikes,
                ordinary_bikes, electric_bikes, empty_spaces, forbidden_spaces,
                updated_at, availability_saved_at_ms
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
        )
        db.beginTransactionNonExclusive()
        try {
            db.delete("youbike_stations", null, null)
            for (rec in catalog.stations) {
                val districtTw = districts.getOrElse(rec.district_idx) { "" }
                val prev = existingByNo[rec.station_no]
                val status = prev?.status ?: 1
                val availableBikes = prev?.availableBikes ?: 0
                val ordinaryBikes = prev?.ordinaryBikes ?: 0
                val electricBikes = prev?.electricBikes ?: 0
                val emptySpaces = prev?.emptySpaces ?: rec.total_spaces
                val forbiddenSpaces = prev?.forbiddenSpaces ?: 0
                val updatedAt = prev?.updatedAt ?: ""

                stmt.clearBindings()
                stmt.bindString(1, rec.station_no)
                stmt.bindLong(2, rec.area_code_num.toLong())
                stmt.bindString(3, rec.name_tw)
                stmt.bindString(4, districtTw)
                stmt.bindString(5, rec.address_tw)
                stmt.bindLong(6, rec.total_spaces.toLong())
                stmt.bindLong(7, rec.lat_e6.toLong())
                stmt.bindLong(8, rec.lon_e6.toLong())
                stmt.bindLong(9, status.toLong())
                stmt.bindLong(10, availableBikes.toLong())
                stmt.bindLong(11, ordinaryBikes.toLong())
                stmt.bindLong(12, electricBikes.toLong())
                stmt.bindLong(13, emptySpaces.toLong())
                stmt.bindLong(14, forbiddenSpaces.toLong())
                stmt.bindString(15, updatedAt)
                stmt.bindLong(16, nowMs)
                stmt.executeInsert()

                mergedList.add(
                    YouBikeStation(
                        stationNo = rec.station_no,
                        areaCode = TaiwanYouBikeAreas.decodeAreaCode(rec.area_code_num),
                        nameTw = rec.name_tw,
                        districtTw = districtTw,
                        addressTw = rec.address_tw,
                        status = status,
                        totalSpaces = rec.total_spaces,
                        availableBikes = availableBikes,
                        ordinaryBikes = ordinaryBikes,
                        electricBikes = electricBikes,
                        emptySpaces = emptySpaces,
                        forbiddenSpaces = forbiddenSpaces,
                        latitude = CoordPacker.fromE6(rec.lat_e6),
                        longitude = CoordPacker.fromE6(rec.lon_e6),
                        updatedAt = updatedAt,
                    ),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            stmt.close()
        }
        return mergedList
    }

    private fun bindYouBikeFullUpsert(
        stmt: SQLiteStatement,
        st: YouBikeStation,
        nowMs: Long,
    ) {
        val areaNum = (TaiwanYouBikeAreas.encodeAreaCode(st.areaCode) ?: 0).toLong()
        stmt.clearBindings()
        stmt.bindString(1, st.stationNo)
        stmt.bindLong(2, areaNum)
        stmt.bindString(3, st.nameTw)
        stmt.bindString(4, st.districtTw)
        stmt.bindString(5, st.addressTw)
        stmt.bindLong(6, st.totalSpaces.toLong())
        stmt.bindLong(7, CoordPacker.toE6(st.latitude).toLong())
        stmt.bindLong(8, CoordPacker.toE6(st.longitude).toLong())
        stmt.bindLong(9, st.status.toLong())
        stmt.bindLong(10, st.availableBikes.toLong())
        stmt.bindLong(11, st.ordinaryBikes.toLong())
        stmt.bindLong(12, st.electricBikes.toLong())
        stmt.bindLong(13, st.emptySpaces.toLong())
        stmt.bindLong(14, st.forbiddenSpaces.toLong())
        stmt.bindString(15, st.updatedAt)
        stmt.bindLong(16, nowMs)
    }

    fun upsertYouBikeStationsBatch(stations: Collection<YouBikeStation>, nowMs: Long) {
        if (stations.isEmpty()) return
        val db = writableDatabase
        val stmt = db.compileStatement(
            """
            INSERT OR REPLACE INTO youbike_stations(
                station_no, area_code_num, name_tw, district_tw, address_tw,
                total_spaces, lat_e6, lon_e6, status, available_bikes,
                ordinary_bikes, electric_bikes, empty_spaces, forbidden_spaces,
                updated_at, availability_saved_at_ms
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
        )
        db.beginTransactionNonExclusive()
        try {
            for (st in stations) {
                bindYouBikeFullUpsert(stmt, st, nowMs)
                stmt.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            stmt.close()
        }
    }

    /**
     * Incrementally persists only changed/removed YouBike stations.
     * Availability-only ticks update live count columns in place (avoiding index maintenance on
     * `idx_youbike_lat_lon` and avoiding rewriting ~2,800 unchanged stations every 15s).
     */
    fun applyIncrementalYouBikeChanges(
        fullUpserts: Collection<YouBikeStation>,
        availabilityUpserts: Collection<YouBikeStation>,
        removedStationNos: Collection<String>,
        nowMs: Long,
    ) {
        if (fullUpserts.isEmpty() && availabilityUpserts.isEmpty() && removedStationNos.isEmpty()) return
        val db = writableDatabase
        val deleteStmt = if (removedStationNos.isNotEmpty()) {
            db.compileStatement("DELETE FROM youbike_stations WHERE station_no = ?")
        } else {
            null
        }
        val updateAvailStmt = if (availabilityUpserts.isNotEmpty()) {
            db.compileStatement(
                """
                UPDATE youbike_stations
                SET status = ?, available_bikes = ?, ordinary_bikes = ?,
                    electric_bikes = ?, empty_spaces = ?, forbidden_spaces = ?,
                    updated_at = ?, availability_saved_at_ms = ?
                WHERE station_no = ?
                """.trimIndent(),
            )
        } else {
            null
        }
        var insertStmt: SQLiteStatement? = null
        fun getOrCompileInsert(): SQLiteStatement {
            return insertStmt ?: db.compileStatement(
                """
                INSERT OR REPLACE INTO youbike_stations(
                    station_no, area_code_num, name_tw, district_tw, address_tw,
                    total_spaces, lat_e6, lon_e6, status, available_bikes,
                    ordinary_bikes, electric_bikes, empty_spaces, forbidden_spaces,
                    updated_at, availability_saved_at_ms
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).also { insertStmt = it }
        }

        db.beginTransactionNonExclusive()
        try {
            if (deleteStmt != null) {
                for (stationNo in removedStationNos) {
                    deleteStmt.clearBindings()
                    deleteStmt.bindString(1, stationNo)
                    deleteStmt.executeUpdateDelete()
                }
            }
            if (fullUpserts.isNotEmpty()) {
                val stmt = getOrCompileInsert()
                for (st in fullUpserts) {
                    bindYouBikeFullUpsert(stmt, st, nowMs)
                    stmt.executeInsert()
                }
            }
            if (updateAvailStmt != null) {
                for (st in availabilityUpserts) {
                    updateAvailStmt.clearBindings()
                    updateAvailStmt.bindLong(1, st.status.toLong())
                    updateAvailStmt.bindLong(2, st.availableBikes.toLong())
                    updateAvailStmt.bindLong(3, st.ordinaryBikes.toLong())
                    updateAvailStmt.bindLong(4, st.electricBikes.toLong())
                    updateAvailStmt.bindLong(5, st.emptySpaces.toLong())
                    updateAvailStmt.bindLong(6, st.forbiddenSpaces.toLong())
                    updateAvailStmt.bindString(7, st.updatedAt)
                    updateAvailStmt.bindLong(8, nowMs)
                    updateAvailStmt.bindString(9, st.stationNo)
                    val rowsUpdated = updateAvailStmt.executeUpdateDelete()
                    if (rowsUpdated == 0) {
                        val stmt = getOrCompileInsert()
                        bindYouBikeFullUpsert(stmt, st, nowMs)
                        stmt.executeInsert()
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            deleteStmt?.close()
            updateAvailStmt?.close()
            insertStmt?.close()
        }
    }

    // ---- Cached Buses Snapshot ----

    fun loadCachedBuses(
        routesById: Map<Int, BusRouteMeta>,
        routesByPathAttr: Map<Int, BusRouteMeta>,
    ): List<BusInfo> {
        val out = ArrayList<BusInfo>(1024)
        readableDatabase.rawQuery(
            """
            SELECT bus_id, main_route_id, path_attribute_id, route_name_fallback,
                   go_back, lat_e6, lon_e6, speed, azimuth_x10, car_type,
                   duty_status, bus_status, data_time_epoch_ms,
                   stop_id, car_on_stop, occupancy_level, passenger_count_plus_one
            FROM cached_buses
            ORDER BY saved_at_ms DESC
            LIMIT ?
            """.trimIndent(),
            arrayOf(MAX_CACHED_BUSES.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                val busId = c.getString(0)
                val mainId = c.getInt(1).takeIf { it > 0 }
                val pathAttrId = c.getInt(2).takeIf { it > 0 }
                val fallbackName = c.getString(3)
                val meta = mainId?.let { routesById[it] }
                    ?: pathAttrId?.let { routesByPathAttr[it] ?: routesById[it] }
                val resolvedMainId = meta?.id ?: mainId
                val resolvedRouteId = (resolvedMainId ?: pathAttrId)?.toString().orEmpty()
                val displayRouteName = meta?.nameZh?.takeIf { it.isNotBlank() }
                    ?: fallbackName.takeIf { it.isNotBlank() }
                    ?: resolvedRouteId.ifBlank { busId }
                val epochMs = c.getLong(12).takeIf { it > 0L }
                val dataTime = if (epochMs != null) TaipeiTimeUtils.formatTaipeiDataTime(epochMs) else ""
                val stopId = c.getInt(13).takeIf { it > 0 }
                val stopPresence = ProtoMappers.decodeStopPresence(c.getInt(14))
                val occupancyLevel = ProtoMappers.decodeOccupancyLevel(c.getInt(15))
                val passengerCountPlusOne = c.getInt(16)
                val passengerCount =
                    if (passengerCountPlusOne > 0) passengerCountPlusOne - 1 else null

                out.add(
                    BusInfo(
                        busId = busId,
                        routeId = resolvedRouteId,
                        mainRouteId = resolvedMainId,
                        pathAttributeId = pathAttrId ?: meta?.pathAttributeId,
                        routeName = displayRouteName,
                        subRouteName = meta?.pathAttributeName.orEmpty(),
                        departureZh = meta?.departureZh.orEmpty(),
                        destinationZh = meta?.destinationZh.orEmpty(),
                        providerName = meta?.providerName.orEmpty(),
                        goBack = c.getInt(4).toString(),
                        latitude = CoordPacker.fromE6(c.getInt(5)),
                        longitude = CoordPacker.fromE6(c.getInt(6)),
                        speed = c.getInt(7),
                        azimuth = c.getInt(8) / 10f,
                        carType = c.getInt(9).toString(),
                        dutyStatus = c.getInt(10).toString(),
                        busStatus = c.getInt(11).toString(),
                        dataTime = dataTime,
                        dataTimeEpochMillis = epochMs,
                        stopId = stopId,
                        stopPresence = stopPresence,
                        occupancyLevel = occupancyLevel,
                        passengerCount = passengerCount,
                    ),
                )
            }
        }
        return out
    }

    private fun bindBusUpsert(
        stmt: SQLiteStatement,
        bus: BusInfo,
        nowMs: Long,
    ) {
        stmt.clearBindings()
        stmt.bindString(1, bus.busId)
        stmt.bindLong(2, (bus.mainRouteId ?: 0).toLong())
        stmt.bindLong(3, (bus.pathAttributeId ?: 0).toLong())
        stmt.bindString(4, bus.routeName)
        stmt.bindLong(5, (bus.goBack.toIntOrNull() ?: 0).toLong())
        stmt.bindLong(6, CoordPacker.toE6(bus.latitude).toLong())
        stmt.bindLong(7, CoordPacker.toE6(bus.longitude).toLong())
        stmt.bindLong(8, bus.speed.toLong())
        stmt.bindLong(9, (bus.azimuth * 10f).toInt().toLong())
        stmt.bindLong(10, (bus.carType.toIntOrNull() ?: 0).toLong())
        stmt.bindLong(11, (bus.dutyStatus.toIntOrNull() ?: 0).toLong())
        stmt.bindLong(12, (bus.busStatus.toIntOrNull() ?: 0).toLong())
        stmt.bindLong(13, bus.dataTimeEpochMillis ?: 0L)
        stmt.bindLong(14, nowMs)
        stmt.bindLong(15, (bus.stopId ?: 0).toLong())
        stmt.bindLong(16, ProtoMappers.encodeStopPresence(bus.stopPresence).toLong())
        stmt.bindLong(17, ProtoMappers.encodeOccupancyLevel(bus.occupancyLevel).toLong())
        stmt.bindLong(18, (bus.passengerCount?.takeIf { it >= 0 }?.plus(1) ?: 0).toLong())
    }

    fun replaceCachedBuses(buses: Collection<BusInfo>, nowMs: Long) {
        if (buses.isEmpty()) return
        val capped = if (buses.size <= MAX_CACHED_BUSES) {
            buses
        } else {
            buses.sortedByDescending { it.dataTimeEpochMillis ?: 0L }.take(MAX_CACHED_BUSES)
        }
        val db = writableDatabase
        val stmt = db.compileStatement(
            """
            INSERT OR REPLACE INTO cached_buses(
                bus_id, main_route_id, path_attribute_id, route_name_fallback,
                go_back, lat_e6, lon_e6, speed, azimuth_x10, car_type,
                duty_status, bus_status, data_time_epoch_ms, saved_at_ms,
                stop_id, car_on_stop, occupancy_level, passenger_count_plus_one
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
        )
        db.beginTransactionNonExclusive()
        try {
            db.delete("cached_buses", null, null)
            for (bus in capped) {
                if (bus.isInactiveRoutePlaceholder) continue
                bindBusUpsert(stmt, bus, nowMs)
                stmt.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            stmt.close()
        }
    }

    /**
     * Incrementally upserts/deletes only dirty buses in a single transaction, enforcing
     * [MAX_CACHED_BUSES] only when the table actually exceeds the cap.
     */
    fun applyIncrementalBusChanges(
        upserts: Collection<BusInfo>,
        removedBusIds: Collection<String>,
        nowMs: Long,
    ) {
        if (upserts.isEmpty() && removedBusIds.isEmpty()) return
        val cappedUpserts = if (upserts.size <= MAX_CACHED_BUSES) {
            upserts
        } else {
            upserts.sortedByDescending { it.dataTimeEpochMillis ?: 0L }.take(MAX_CACHED_BUSES)
        }
        val db = writableDatabase
        val deleteStmt = if (removedBusIds.isNotEmpty()) {
            db.compileStatement("DELETE FROM cached_buses WHERE bus_id = ?")
        } else {
            null
        }
        val upsertStmt = if (cappedUpserts.isNotEmpty()) {
            db.compileStatement(
                """
                INSERT OR REPLACE INTO cached_buses(
                    bus_id, main_route_id, path_attribute_id, route_name_fallback,
                    go_back, lat_e6, lon_e6, speed, azimuth_x10, car_type,
                    duty_status, bus_status, data_time_epoch_ms, saved_at_ms,
                    stop_id, car_on_stop, occupancy_level, passenger_count_plus_one
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            )
        } else {
            null
        }
        db.beginTransactionNonExclusive()
        try {
            if (deleteStmt != null) {
                for (busId in removedBusIds) {
                    deleteStmt.clearBindings()
                    deleteStmt.bindString(1, busId)
                    deleteStmt.executeUpdateDelete()
                }
            }
            if (upsertStmt != null) {
                for (bus in cappedUpserts) {
                    if (bus.isInactiveRoutePlaceholder) continue
                    bindBusUpsert(upsertStmt, bus, nowMs)
                    upsertStmt.executeInsert()
                }
                val rowCount = DatabaseUtils.queryNumEntries(db, "cached_buses")
                if (rowCount > MAX_CACHED_BUSES) {
                    db.execSQL(
                        """
                        DELETE FROM cached_buses
                        WHERE bus_id IN (
                            SELECT bus_id FROM cached_buses
                            ORDER BY saved_at_ms DESC, data_time_epoch_ms DESC
                            LIMIT -1 OFFSET ?
                        )
                        """.trimIndent(),
                        arrayOf(MAX_CACHED_BUSES),
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            deleteStmt?.close()
            upsertStmt?.close()
        }
    }

    // ---- Citywide Route Active Counts ----

    fun loadRouteActiveCounts(): Map<Int, RouteActiveCountInfo> {
        val out = HashMap<Int, RouteActiveCountInfo>(1024)
        readableDatabase.rawQuery(
            "SELECT main_route_id, go_count, back_count, other_count FROM route_active_counts",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getInt(0)
                out[id] = RouteActiveCountInfo(
                    mainRouteId = id,
                    goCount = c.getInt(1),
                    backCount = c.getInt(2),
                    otherCount = c.getInt(3),
                )
            }
        }
        return out
    }

    fun replaceRouteActiveCounts(counts: Map<Int, RouteActiveCountInfo>) {
        val db = writableDatabase
        val stmt = db.compileStatement(
            "INSERT OR REPLACE INTO route_active_counts(main_route_id, go_count, back_count, other_count) VALUES (?, ?, ?, ?)",
        )
        db.beginTransactionNonExclusive()
        try {
            db.delete("route_active_counts", null, null)
            for ((routeId, info) in counts) {
                stmt.clearBindings()
                stmt.bindLong(1, routeId.toLong())
                stmt.bindLong(2, info.goCount.toLong())
                stmt.bindLong(3, info.backCount.toLong())
                stmt.bindLong(4, info.otherCount.toLong())
                stmt.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            stmt.close()
        }
    }

    /**
     * Incrementally upserts/deletes only changed route active counts.
     */
    fun applyIncrementalRouteActiveCountChanges(
        upserts: Collection<RouteActiveCountInfo>,
        removedRouteIds: Collection<Int>,
    ) {
        if (upserts.isEmpty() && removedRouteIds.isEmpty()) return
        val db = writableDatabase
        val deleteStmt = if (removedRouteIds.isNotEmpty()) {
            db.compileStatement("DELETE FROM route_active_counts WHERE main_route_id = ?")
        } else {
            null
        }
        val upsertStmt = if (upserts.isNotEmpty()) {
            db.compileStatement(
                "INSERT OR REPLACE INTO route_active_counts(main_route_id, go_count, back_count, other_count) VALUES (?, ?, ?, ?)",
            )
        } else {
            null
        }
        db.beginTransactionNonExclusive()
        try {
            if (deleteStmt != null) {
                for (routeId in removedRouteIds) {
                    deleteStmt.clearBindings()
                    deleteStmt.bindLong(1, routeId.toLong())
                    deleteStmt.executeUpdateDelete()
                }
            }
            if (upsertStmt != null) {
                for (info in upserts) {
                    upsertStmt.clearBindings()
                    upsertStmt.bindLong(1, info.mainRouteId.toLong())
                    upsertStmt.bindLong(2, info.goCount.toLong())
                    upsertStmt.bindLong(3, info.backCount.toLong())
                    upsertStmt.bindLong(4, info.otherCount.toLong())
                    upsertStmt.executeInsert()
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            deleteStmt?.close()
            upsertStmt?.close()
        }
    }

    companion object {
        private const val DB_NAME = "taipeibus_offline_cache.db"
        private const val DB_VERSION = 2

        const val KEY_STATIC_BUNDLE = "static_bundle"
        const val KEY_YOUBIKE_CATALOG = "youbike_static_catalog"

        private const val META_BUS_UPDATE_TIME = "bus_update_time"
        private const val META_TOTAL_ACTIVE_BUSES = "total_active_buses"
        private const val MAX_CACHED_BUSES = 3_000

        private const val BLOB_DIRECT_READ_THRESHOLD = 1_000_000
        private const val BLOB_CHUNK_SIZE = 1_000_000
        private const val BLOB_COMPRESS_MIN_BYTES = 1024

        internal fun isGzipped(bytes: ByteArray): Boolean {
            return bytes.size >= 2 &&
                bytes[0] == 0x1f.toByte() &&
                bytes[1] == 0x8b.toByte()
        }

        internal fun compressBlobIfBeneficial(bytes: ByteArray): ByteArray {
            if (bytes.size < BLOB_COMPRESS_MIN_BYTES || isGzipped(bytes)) return bytes
            val baos = ByteArrayOutputStream(bytes.size / 2)
            GZIPOutputStream(baos).use { gzip ->
                gzip.write(bytes)
            }
            val compressed = baos.toByteArray()
            return if (compressed.size < bytes.size) compressed else bytes
        }

        internal fun decompressBlobIfGzipped(bytes: ByteArray): ByteArray {
            if (!isGzipped(bytes)) return bytes
            return GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
        }
    }
}
