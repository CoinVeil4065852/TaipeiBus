package com.example.taipeibus.backend.storage

import com.example.taipeibus.proto.v1.ArrivalBusSuggestion
import com.example.taipeibus.proto.v1.BusArrivalEventRecord
import com.example.taipeibus.shared.TaipeiTimeUtils
import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe SQLite store backing:
 * - `generated_route_shapes`: road-snapped shapes generated for upstream routes missing WKT data.
 * - `bus_arrivals`: rolling log of bus arrivals across Taipei & New Taipei (default 10 weeks / 70 days).
 * - `bus_arrival_summary`: compact per-bus rollup for fast `/v1/history/buses/suggest` queries.
 *
 * Supports both file-backed (`jdbc:sqlite:<path>`, WAL mode) and in-memory (`:memory:`) modes.
 */
class BackendSqliteStore(
    dbPath: String,
) : Closeable {

    private val isInMemory: Boolean = dbPath == ":memory:"
    private val lock = Any()
    private val connection: Connection
    private val cachedArrivalRowCount = AtomicLong(0L)

    init {
        if (!isInMemory) {
            val file = File(dbPath)
            file.parentFile?.mkdirs()
        }
        Class.forName("org.sqlite.JDBC")
        val jdbcUrl = if (isInMemory) "jdbc:sqlite::memory:" else "jdbc:sqlite:$dbPath"
        connection = DriverManager.getConnection(jdbcUrl)
        initializeDatabase()
    }

    private fun initializeDatabase() = synchronized(lock) {
        connection.createStatement().use { stmt ->
            if (!isInMemory) {
                stmt.execute("PRAGMA journal_mode = WAL;")
            }
            stmt.execute("PRAGMA synchronous = NORMAL;")
            stmt.execute("PRAGMA busy_timeout = 5000;")
            stmt.execute("PRAGMA cache_size = -16000;")
            stmt.execute("PRAGMA temp_store = FILE;")
            stmt.execute("PRAGMA wal_autocheckpoint = 1000;")

            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS generated_route_shapes (
                    route_id INTEGER PRIMARY KEY NOT NULL,
                    stops_hash TEXT NOT NULL,
                    payload BLOB NOT NULL,
                    generated_at_ms INTEGER NOT NULL
                );
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS bus_arrivals (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    bus_id TEXT NOT NULL,
                    bus_id_norm TEXT NOT NULL,
                    route_id INTEGER NOT NULL,
                    route_name TEXT NOT NULL,
                    go_back INTEGER NOT NULL,
                    stop_id INTEGER NOT NULL,
                    stop_name TEXT NOT NULL,
                    arrived_at_ms INTEGER NOT NULL,
                    occupancy_level INTEGER NOT NULL DEFAULT 0,
                    passenger_count_plus_one INTEGER NOT NULL DEFAULT 0
                );
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE INDEX IF NOT EXISTS idx_arrivals_bus_norm_time
                ON bus_arrivals (bus_id_norm, arrived_at_ms DESC);
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE INDEX IF NOT EXISTS idx_arrivals_stop_time
                ON bus_arrivals (stop_id, arrived_at_ms DESC);
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE INDEX IF NOT EXISTS idx_arrivals_stop_name_time
                ON bus_arrivals (stop_name, arrived_at_ms DESC);
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE INDEX IF NOT EXISTS idx_arrivals_time
                ON bus_arrivals (arrived_at_ms);
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS bus_arrival_summary (
                    bus_id_norm TEXT PRIMARY KEY NOT NULL,
                    bus_id TEXT NOT NULL,
                    last_route_id INTEGER NOT NULL,
                    last_route_name TEXT NOT NULL,
                    last_arrived_at_ms INTEGER NOT NULL,
                    arrival_count INTEGER NOT NULL DEFAULT 1
                );
                """.trimIndent(),
            )
            stmt.execute(
                """
                CREATE INDEX IF NOT EXISTS idx_bus_summary_last_ts
                ON bus_arrival_summary (last_arrived_at_ms DESC);
                """.trimIndent(),
            )

            val initialCount = stmt.executeQuery("SELECT COUNT(*) FROM bus_arrivals").use { rs ->
                if (rs.next()) rs.getLong(1) else 0L
            }
            cachedArrivalRowCount.set(initialCount)

            if (initialCount > 0L) {
                val summaryCount =
                    stmt.executeQuery("SELECT COUNT(*) FROM bus_arrival_summary").use { rs ->
                        if (rs.next()) rs.getLong(1) else 0L
                    }
                if (summaryCount == 0L) {
                    stmt.execute(
                        """
                        INSERT OR REPLACE INTO bus_arrival_summary (
                            bus_id_norm, bus_id, last_route_id, last_route_name, last_arrived_at_ms, arrival_count
                        )
                        SELECT latest.bus_id_norm, latest.bus_id, latest.route_id, latest.route_name, agg.last_ts, agg.cnt
                        FROM (
                            SELECT bus_id_norm, MAX(arrived_at_ms) AS last_ts, MAX(id) AS max_id, COUNT(*) AS cnt
                            FROM bus_arrivals
                            GROUP BY bus_id_norm
                        ) agg
                        JOIN bus_arrivals latest ON latest.id = agg.max_id
                        """.trimIndent(),
                    )
                }
            }
        }
    }

    fun getGeneratedRouteShape(routeId: Int, stopsHash: String): ByteArray? = synchronized(lock) {
        connection.prepareStatement(
            "SELECT payload FROM generated_route_shapes WHERE route_id = ? AND stops_hash = ?",
        ).use { ps ->
            ps.setInt(1, routeId)
            ps.setString(2, stopsHash)
            ps.executeQuery().use { rs ->
                if (rs.next()) rs.getBytes(1) else null
            }
        }
    }

    fun putGeneratedRouteShape(
        routeId: Int,
        stopsHash: String,
        payload: ByteArray,
        generatedAtMs: Long,
    ) = synchronized(lock) {
        connection.prepareStatement(
            """
            INSERT INTO generated_route_shapes (route_id, stops_hash, payload, generated_at_ms)
            VALUES (?, ?, ?, ?)
            ON CONFLICT(route_id) DO UPDATE SET
                stops_hash = excluded.stops_hash,
                payload = excluded.payload,
                generated_at_ms = excluded.generated_at_ms
            """.trimIndent(),
        ).use { ps ->
            ps.setInt(1, routeId)
            ps.setString(2, stopsHash)
            ps.setBytes(3, payload)
            ps.setLong(4, generatedAtMs)
            ps.executeUpdate()
        }
    }

    fun insertArrivalsBatch(events: List<BusArrivalEventRecord>) {
        if (events.isEmpty()) return
        synchronized(lock) {
            val prevAutoCommit = connection.autoCommit
            connection.autoCommit = false
            try {
                connection.prepareStatement(
                    """
                    INSERT INTO bus_arrivals (
                        bus_id, bus_id_norm, route_id, route_name, go_back,
                        stop_id, stop_name, arrived_at_ms, occupancy_level, passenger_count_plus_one
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                ).use { ps ->
                    connection.prepareStatement(
                        """
                        INSERT INTO bus_arrival_summary (
                            bus_id_norm, bus_id, last_route_id, last_route_name, last_arrived_at_ms, arrival_count
                        ) VALUES (?, ?, ?, ?, ?, 1)
                        ON CONFLICT(bus_id_norm) DO UPDATE SET
                            bus_id = CASE
                                WHEN excluded.last_arrived_at_ms >= bus_arrival_summary.last_arrived_at_ms THEN excluded.bus_id
                                ELSE bus_arrival_summary.bus_id
                            END,
                            last_route_id = CASE
                                WHEN excluded.last_arrived_at_ms >= bus_arrival_summary.last_arrived_at_ms THEN excluded.last_route_id
                                ELSE bus_arrival_summary.last_route_id
                            END,
                            last_route_name = CASE
                                WHEN excluded.last_arrived_at_ms >= bus_arrival_summary.last_arrived_at_ms THEN excluded.last_route_name
                                ELSE bus_arrival_summary.last_route_name
                            END,
                            last_arrived_at_ms = CASE
                                WHEN excluded.last_arrived_at_ms >= bus_arrival_summary.last_arrived_at_ms THEN excluded.last_arrived_at_ms
                                ELSE bus_arrival_summary.last_arrived_at_ms
                            END,
                            arrival_count = bus_arrival_summary.arrival_count + 1
                        """.trimIndent(),
                    ).use { summaryPs ->
                        for (evt in events) {
                            val norm = TaipeiTimeUtils.normalizePlate(evt.bus_id)
                            ps.setString(1, evt.bus_id)
                            ps.setString(2, norm)
                            ps.setInt(3, evt.route_id)
                            ps.setString(4, evt.route_name)
                            ps.setInt(5, evt.go_back)
                            ps.setInt(6, evt.stop_id)
                            ps.setString(7, evt.stop_name)
                            ps.setLong(8, evt.arrived_at_ms)
                            ps.setInt(9, evt.occupancy_level)
                            ps.setInt(10, evt.passenger_count_plus_one)
                            ps.addBatch()

                            if (norm.isNotEmpty()) {
                                summaryPs.setString(1, norm)
                                summaryPs.setString(2, evt.bus_id)
                                summaryPs.setInt(3, evt.route_id)
                                summaryPs.setString(4, evt.route_name)
                                summaryPs.setLong(5, evt.arrived_at_ms)
                                summaryPs.addBatch()
                            }
                        }
                        ps.executeBatch()
                        summaryPs.executeBatch()
                    }
                }
                connection.commit()
                cachedArrivalRowCount.addAndGet(events.size.toLong())
            } catch (e: Exception) {
                runCatching { connection.rollback() }
                throw e
            } finally {
                connection.autoCommit = prevAutoCommit
            }
        }
    }

    fun queryBusArrivals(
        busIdQuery: String,
        fromMs: Long,
        toMs: Long,
        beforeMs: Long?,
        routeId: Int?,
        limit: Int,
    ): Pair<List<BusArrivalEventRecord>, Boolean> = synchronized(lock) {
        val norm = TaipeiTimeUtils.normalizePlate(busIdQuery)
        if (norm.isEmpty()) return@synchronized emptyList<BusArrivalEventRecord>() to false

        val clampedLimit = limit.coerceIn(1, 300)
        val upperBound = if (beforeMs != null && beforeMs > 0L) minOf(toMs, beforeMs - 1L) else toMs
        val sql = buildString {
            append(
                """
                SELECT id, bus_id, route_id, route_name, go_back, stop_id, stop_name,
                       arrived_at_ms, occupancy_level, passenger_count_plus_one
                FROM bus_arrivals
                WHERE bus_id_norm = ?
                  AND arrived_at_ms >= ?
                  AND arrived_at_ms <= ?
                """.trimIndent(),
            )
            if (routeId != null && routeId > 0) {
                append(" AND route_id = ?")
            }
            append(" ORDER BY arrived_at_ms DESC, id DESC LIMIT ?")
        }

        connection.prepareStatement(sql).use { ps ->
            var idx = 1
            ps.setString(idx++, norm)
            ps.setLong(idx++, fromMs)
            ps.setLong(idx++, upperBound)
            if (routeId != null && routeId > 0) {
                ps.setInt(idx++, routeId)
            }
            ps.setInt(idx, clampedLimit + 1)
            ps.executeQuery().use { rs ->
                readEventsPage(rs, clampedLimit)
            }
        }
    }

    fun queryStationArrivals(
        stopName: String?,
        stopIds: List<Int>,
        routeId: Int?,
        goBack: Int?,
        fromMs: Long,
        toMs: Long,
        beforeMs: Long?,
        limit: Int,
    ): Pair<List<BusArrivalEventRecord>, Boolean> = synchronized(lock) {
        val cleanIds = stopIds.filter { it > 0 }.distinct()
        val cleanName = stopName?.trim().orEmpty()
        if (cleanIds.isEmpty() && cleanName.isEmpty()) {
            return@synchronized emptyList<BusArrivalEventRecord>() to false
        }

        val clampedLimit = limit.coerceIn(1, 300)
        val upperBound = if (beforeMs != null && beforeMs > 0L) minOf(toMs, beforeMs - 1L) else toMs
        val altTai = cleanName.replace('臺', '台')
        val altTraditional = cleanName.replace('台', '臺')
        val matchBothTaiVariants = cleanIds.isEmpty() && altTai != altTraditional
        val sql = buildString {
            append(
                """
                SELECT id, bus_id, route_id, route_name, go_back, stop_id, stop_name,
                       arrived_at_ms, occupancy_level, passenger_count_plus_one
                FROM bus_arrivals
                WHERE arrived_at_ms >= ?
                  AND arrived_at_ms <= ?
                """.trimIndent(),
            )
            if (cleanIds.isNotEmpty()) {
                append(" AND stop_id IN (")
                append(cleanIds.joinToString(",") { "?" })
                append(')')
            } else if (matchBothTaiVariants) {
                append(" AND stop_name IN (?, ?)")
            } else {
                append(" AND stop_name = ?")
            }
            if (routeId != null && routeId > 0) {
                append(" AND route_id = ?")
            }
            if (goBack != null && goBack in 0..2) {
                append(" AND go_back = ?")
            }
            append(" ORDER BY arrived_at_ms DESC, id DESC LIMIT ?")
        }

        connection.prepareStatement(sql).use { ps ->
            var idx = 1
            ps.setLong(idx++, fromMs)
            ps.setLong(idx++, upperBound)
            if (cleanIds.isNotEmpty()) {
                for (id in cleanIds) ps.setInt(idx++, id)
            } else if (matchBothTaiVariants) {
                ps.setString(idx++, altTai)
                ps.setString(idx++, altTraditional)
            } else {
                ps.setString(idx++, cleanName)
            }
            if (routeId != null && routeId > 0) {
                ps.setInt(idx++, routeId)
            }
            if (goBack != null && goBack in 0..2) {
                ps.setInt(idx++, goBack)
            }
            ps.setInt(idx, clampedLimit + 1)
            ps.executeQuery().use { rs ->
                readEventsPage(rs, clampedLimit)
            }
        }
    }

    fun suggestBuses(
        query: String,
        sinceMs: Long,
        limit: Int,
    ): List<ArrivalBusSuggestion> = synchronized(lock) {
        val normQ = TaipeiTimeUtils.normalizePlate(query)
        val clampedLimit = limit.coerceIn(1, 50)
        val sql = buildString {
            append(
                """
                SELECT bus_id, last_route_id, last_route_name, last_arrived_at_ms, arrival_count
                FROM bus_arrival_summary
                WHERE last_arrived_at_ms >= ?
                """.trimIndent(),
            )
            if (normQ.isNotEmpty()) {
                append(" AND bus_id_norm LIKE ?")
            }
            append(" ORDER BY last_arrived_at_ms DESC LIMIT ?")
        }

        val out = ArrayList<ArrivalBusSuggestion>(clampedLimit)
        connection.prepareStatement(sql).use { ps ->
            var idx = 1
            ps.setLong(idx++, sinceMs)
            if (normQ.isNotEmpty()) {
                ps.setString(idx++, "%$normQ%")
            }
            ps.setInt(idx, clampedLimit)
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    out.add(
                        ArrivalBusSuggestion(
                            bus_id = rs.getString(1),
                            last_route_id = rs.getInt(2),
                            last_route_name = rs.getString(3),
                            last_arrived_at_ms = rs.getLong(4),
                            arrival_count = rs.getInt(5).coerceAtLeast(0),
                        ),
                    )
                }
            }
        }
        out
    }

    fun pruneArrivalsBefore(cutoffEpochMs: Long, maxRowsPerBatch: Int = 20_000): Int {
        var totalDeleted = 0
        val batchSize = maxRowsPerBatch.coerceAtLeast(100)
        while (true) {
            val deleted = synchronized(lock) {
                val idsToDelete = ArrayList<Long>()
                val decrementsByBusNorm = HashMap<String, Int>()
                connection.prepareStatement(
                    """
                    SELECT id, bus_id_norm FROM bus_arrivals
                    WHERE arrived_at_ms < ?
                    LIMIT ?
                    """.trimIndent(),
                ).use { selectPs ->
                    selectPs.setLong(1, cutoffEpochMs)
                    selectPs.setInt(2, batchSize)
                    selectPs.executeQuery().use { rs ->
                        while (rs.next()) {
                            idsToDelete.add(rs.getLong(1))
                            val norm = rs.getString(2)
                            if (norm.isNotEmpty()) {
                                decrementsByBusNorm[norm] = (decrementsByBusNorm[norm] ?: 0) + 1
                            }
                        }
                    }
                }
                if (idsToDelete.isEmpty()) return@synchronized 0

                val prevAutoCommit = connection.autoCommit
                connection.autoCommit = false
                try {
                    connection.prepareStatement("DELETE FROM bus_arrivals WHERE id = ?")
                        .use { delPs ->
                            for (id in idsToDelete) {
                                delPs.setLong(1, id)
                                delPs.addBatch()
                            }
                            delPs.executeBatch()
                        }
                    if (decrementsByBusNorm.isNotEmpty()) {
                        connection.prepareStatement(
                            """
                            UPDATE bus_arrival_summary
                            SET arrival_count = MAX(0, arrival_count - ?)
                            WHERE bus_id_norm = ?
                            """.trimIndent(),
                        ).use { decPs ->
                            for ((norm, count) in decrementsByBusNorm) {
                                decPs.setInt(1, count)
                                decPs.setString(2, norm)
                                decPs.addBatch()
                            }
                            decPs.executeBatch()
                        }
                    }
                    connection.prepareStatement(
                        """
                        DELETE FROM bus_arrival_summary
                        WHERE arrival_count <= 0 OR last_arrived_at_ms < ?
                        """.trimIndent(),
                    ).use { cleanPs ->
                        cleanPs.setLong(1, cutoffEpochMs)
                        cleanPs.executeUpdate()
                    }
                    connection.commit()
                    idsToDelete.size
                } catch (e: Exception) {
                    runCatching { connection.rollback() }
                    throw e
                } finally {
                    connection.autoCommit = prevAutoCommit
                }
            }
            if (deleted > 0) {
                cachedArrivalRowCount.updateAndGet { (it - deleted.toLong()).coerceAtLeast(0L) }
                totalDeleted += deleted
            }
            if (deleted < batchSize) break
        }
        return totalDeleted
    }

    fun totalArrivalRowCount(): Long = cachedArrivalRowCount.get()

    override fun close() {
        synchronized(lock) {
            runCatching { connection.close() }
        }
    }

    private fun readEventsPage(
        rs: ResultSet,
        limit: Int
    ): Pair<List<BusArrivalEventRecord>, Boolean> {
        val list = ArrayList<BusArrivalEventRecord>(limit + 1)
        while (rs.next()) {
            list.add(
                BusArrivalEventRecord(
                    id = rs.getLong(1),
                    bus_id = rs.getString(2),
                    route_id = rs.getInt(3),
                    route_name = rs.getString(4),
                    go_back = rs.getInt(5).coerceAtLeast(0),
                    stop_id = rs.getInt(6),
                    stop_name = rs.getString(7),
                    arrived_at_ms = rs.getLong(8),
                    occupancy_level = rs.getInt(9).coerceAtLeast(0),
                    passenger_count_plus_one = rs.getInt(10).coerceAtLeast(0),
                ),
            )
        }
        val hasMore = list.size > limit
        val trimmed = if (hasMore) list.subList(0, limit).toList() else list
        return trimmed to hasMore
    }

    companion object {
        const val DEFAULT_DB_FILE_NAME = "taipeibus_backend.db"

        fun openInMemory(): BackendSqliteStore = BackendSqliteStore(":memory:")
    }
}
