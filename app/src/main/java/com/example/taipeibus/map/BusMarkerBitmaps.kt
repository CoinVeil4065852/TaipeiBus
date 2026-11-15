package com.example.taipeibus.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import com.example.taipeibus.data.YouBikeStation
import kotlin.math.roundToInt

object BusMarkerBitmaps {
    private const val MAX_BITMAP_CACHE_ENTRIES = 2400
    private val bitmapCache = LruCache<String, Bitmap>(MAX_BITMAP_CACHE_ENTRIES)

    private inline fun getOrCreateBitmap(key: String, creator: () -> Bitmap): Bitmap {
        synchronized(bitmapCache) {
            val existing = bitmapCache.get(key)
            if (existing != null && !existing.isRecycled) return existing
            val created = creator()
            bitmapCache.put(key, created)
            return created
        }
    }

    const val IMAGE_BUS_NORMAL = "taipei-bus-top-normal"
    const val IMAGE_BUS_SAME_LINE = "taipei-bus-top-sameline"
    const val IMAGE_BUS_SAME_LINE_OPPOSITE = "taipei-bus-top-sameline-opposite"
    const val IMAGE_BUS_PINNED = "taipei-bus-top-pinned"
    const val IMAGE_BUS_SELECTED = "taipei-bus-top-selected"
    const val IMAGE_STATION = "taipei-bus-station-icon"
    const val IMAGE_STATION_SELECTED = "taipei-bus-station-selected-icon"
    const val IMAGE_STATION_OPPOSITE_DOT = "taipei-bus-station-opposite-dot"
    const val IMAGE_ROUTE_DIRECTION_ARROW = "taipei-route-direction-arrow"
    const val IMAGE_METRO_STATION = "taipei-metro-station-icon"
    const val IMAGE_METRO_EXIT_PREFIX = "taipei-metro-exit-"

    enum class BusVisualVariant {
        NORMAL,
        SAME_LINE_OPPOSITE,
        SAME_LINE,
        PINNED,
        SELECTED,
    }

    /**
     * Renders a realistic top-down (bird's-eye view) city bus pointing straight UP (0° North).
     * MapLibre rotates this sprite around its center by each bus's live heading azimuth.
     */
    fun createTopViewBusIcon(context: Context, variant: BusVisualVariant): Bitmap {
        val metrics = context.resources.displayMetrics
        val cacheKey = "bus_${metrics.densityDpi}_${variant.ordinal}"
        return getOrCreateBitmap(cacheKey) {
            renderTopViewBusIcon(metrics.density, metrics.densityDpi, variant)
        }
    }

    private fun renderTopViewBusIcon(
        density: Float,
        densityDpi: Int,
        variant: BusVisualVariant,
    ): Bitmap {
        val isEmphasized = variant != BusVisualVariant.NORMAL
        val canvasDp = when (variant) {
            BusVisualVariant.SELECTED -> 54f
            BusVisualVariant.PINNED -> 50f
            BusVisualVariant.SAME_LINE -> 48f
            BusVisualVariant.SAME_LINE_OPPOSITE -> 46f
            BusVisualVariant.NORMAL -> 42f
        }
        val sizePx = (canvasDp * density).roundToInt().coerceAtLeast(48)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            this.density = densityDpi
        }
        val canvas = Canvas(bitmap)

        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val bodyPrimary: Int
        val roofPanelColor: Int
        val trimColor: Int
        val arrowColor: Int
        val haloColor: Int?

        when (variant) {
            BusVisualVariant.NORMAL -> {
                bodyPrimary = Color.rgb(18, 108, 214)
                roofPanelColor = Color.rgb(66, 152, 245)
                trimColor = Color.WHITE
                arrowColor = Color.rgb(13, 71, 161)
                haloColor = null
            }
            BusVisualVariant.SAME_LINE_OPPOSITE -> {
                // Same coral-terracotta hue family as active direction & opposite path, less bright/desaturated
                bodyPrimary = Color.rgb(166, 77, 50)
                roofPanelColor = Color.rgb(198, 113, 86)
                trimColor = Color.rgb(245, 236, 232)
                arrowColor = Color.rgb(127, 55, 34)
                haloColor = Color.argb(60, 178, 90, 64)
            }
            BusVisualVariant.SAME_LINE -> {
                // Vivid electric coral-vermilion: matches highlighted path hue while popping prominently above it
                bodyPrimary = Color.rgb(255, 61, 0)
                roofPanelColor = Color.rgb(255, 117, 57)
                trimColor = Color.WHITE
                arrowColor = Color.rgb(213, 0, 0)
                haloColor = Color.argb(98, 255, 87, 34)
            }
            BusVisualVariant.PINNED -> {
                // Distinct royal violet-indigo body with luminous amethyst roof & golden-amber crown rim
                bodyPrimary = Color.rgb(98, 0, 234)
                roofPanelColor = Color.rgb(157, 70, 255)
                trimColor = Color.rgb(255, 213, 79)
                arrowColor = Color.rgb(74, 20, 140)
                haloColor = Color.argb(104, 124, 77, 255)
            }
            BusVisualVariant.SELECTED -> {
                // High-impact scarlet-vermilion with warm ivory-gold rim & bright glow
                bodyPrimary = Color.rgb(229, 28, 0)
                roofPanelColor = Color.rgb(255, 87, 34)
                trimColor = Color.rgb(255, 248, 225)
                arrowColor = Color.rgb(183, 28, 28)
                haloColor = Color.argb(124, 255, 61, 0)
            }
        }

        val scale = if (isEmphasized) 1.10f else 1.0f
        val busHalfW = 7.4f * density * scale
        val busHalfL = 14.8f * density * scale
        val centerY = cy + (1.6f * density)
        val busTop = centerY - busHalfL
        val busBottom = centerY + busHalfL
        val busLeft = cx - busHalfW
        val busRight = cx + busHalfW

        if (haloColor != null) {
            paint.style = Paint.Style.FILL
            paint.color = haloColor
            val haloRect = RectF(
                busLeft - 4.2f * density,
                busTop - 6.5f * density,
                busRight + 4.2f * density,
                busBottom + 4.2f * density,
            )
            canvas.drawRoundRect(haloRect, 11f * density, 11f * density, paint)
        }

        val tipY = busTop - 5.4f * density * scale
        val baseY = busTop - 0.8f * density
        val arrowHalfW = 4.6f * density * scale

        val arrowOuterPath = Path().apply {
            moveTo(cx, tipY - 1.1f * density)
            lineTo(cx + arrowHalfW + 1.1f * density, baseY + 0.8f * density)
            lineTo(cx, baseY - 0.8f * density)
            lineTo(cx - arrowHalfW - 1.1f * density, baseY + 0.8f * density)
            close()
        }
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawPath(arrowOuterPath, paint)

        val arrowInnerPath = Path().apply {
            moveTo(cx, tipY)
            lineTo(cx + arrowHalfW, baseY)
            lineTo(cx, baseY - 1.5f * density)
            lineTo(cx - arrowHalfW, baseY)
            close()
        }
        paint.color = if (variant == BusVisualVariant.PINNED) bodyPrimary else arrowColor
        canvas.drawPath(arrowInnerPath, paint)

        paint.color = Color.argb(68, 0, 0, 0)
        val shadowRect = RectF(
            busLeft - 0.8f * density,
            busTop + 1.4f * density,
            busRight + 1.4f * density,
            busBottom + 2.0f * density,
        )
        canvas.drawRoundRect(shadowRect, 4.6f * density, 4.6f * density, paint)

        val mirrorTop = busTop + 2.6f * density * scale
        val mirrorBottom = mirrorTop + 3.2f * density * scale
        val mirrorOut = 2.1f * density * scale
        paint.color = Color.rgb(38, 50, 56)
        canvas.drawRoundRect(
            RectF(busLeft - mirrorOut, mirrorTop, busLeft + 0.5f * density, mirrorBottom),
            density,
            density,
            paint,
        )
        canvas.drawRoundRect(
            RectF(busRight - 0.5f * density, mirrorTop, busRight + mirrorOut, mirrorBottom),
            density,
            density,
            paint,
        )

        val outerStroke = 1.4f * density
        val trimRect = RectF(
            busLeft - outerStroke,
            busTop - outerStroke,
            busRight + outerStroke,
            busBottom + outerStroke,
        )
        paint.color = trimColor
        canvas.drawRoundRect(trimRect, 4.8f * density, 4.8f * density, paint)

        val bodyRect = RectF(busLeft, busTop, busRight, busBottom)
        paint.color = bodyPrimary
        canvas.drawRoundRect(bodyRect, 3.8f * density, 3.8f * density, paint)

        val sideGlassTop = busTop + 5.6f * density * scale
        val sideGlassBottom = busBottom - 3.0f * density * scale
        val sideGlassW = 1.15f * density * scale
        paint.color = Color.rgb(22, 35, 46)
        canvas.drawRoundRect(
            RectF(busLeft + 0.45f * density, sideGlassTop, busLeft + 0.45f * density + sideGlassW, sideGlassBottom),
            0.6f * density,
            0.6f * density,
            paint,
        )
        canvas.drawRoundRect(
            RectF(busRight - 0.45f * density - sideGlassW, sideGlassTop, busRight - 0.45f * density, sideGlassBottom),
            0.6f * density,
            0.6f * density,
            paint,
        )

        val wsLeft = busLeft + 1.3f * density * scale
        val wsRight = busRight - 1.3f * density * scale
        val wsTop = busTop + 1.5f * density * scale
        val wsBottom = busTop + 6.2f * density * scale
        val wsRect = RectF(wsLeft, wsTop, wsRight, wsBottom)
        paint.color = Color.rgb(18, 32, 43)
        canvas.drawRoundRect(wsRect, 2.4f * density, 2.4f * density, paint)

        paint.color = Color.argb(120, 179, 229, 252)
        val glarePath = Path().apply {
            moveTo(wsLeft + 1.0f * density, wsTop + 0.8f * density)
            lineTo(cx + 1.2f * density, wsTop + 0.8f * density)
            lineTo(cx - 1.6f * density, wsBottom - 0.9f * density)
            lineTo(wsLeft + 1.0f * density, wsBottom - 0.9f * density)
            close()
        }
        canvas.drawPath(glarePath, paint)

        paint.color = Color.rgb(255, 249, 196)
        val hlW = 2.3f * density * scale
        val hlH = 1.2f * density * scale
        val hlY = busTop + 0.35f * density
        canvas.drawRoundRect(
            RectF(busLeft + 1.2f * density, hlY, busLeft + 1.2f * density + hlW, hlY + hlH),
            0.6f * density,
            0.6f * density,
            paint,
        )
        canvas.drawRoundRect(
            RectF(busRight - 1.2f * density - hlW, hlY, busRight - 1.2f * density, hlY + hlH),
            0.6f * density,
            0.6f * density,
            paint,
        )

        val roofLeft = busLeft + 2.1f * density * scale
        val roofRight = busRight - 2.1f * density * scale
        val roofTop = wsBottom + 1.0f * density * scale
        val roofBottom = busBottom - 2.6f * density * scale
        paint.color = roofPanelColor
        canvas.drawRoundRect(
            RectF(roofLeft, roofTop, roofRight, roofBottom),
            1.8f * density,
            1.8f * density,
            paint,
        )

        val hatchHalf = 2.0f * density * scale
        val hatchCenterY = roofTop + 3.4f * density * scale
        paint.color = Color.argb(215, 245, 248, 250)
        canvas.drawRoundRect(
            RectF(cx - hatchHalf, hatchCenterY - hatchHalf * 0.75f, cx + hatchHalf, hatchCenterY + hatchHalf * 0.75f),
            0.8f * density,
            0.8f * density,
            paint,
        )

        val acHalfW = 3.2f * density * scale
        val acTop = hatchCenterY + 3.0f * density * scale
        val acBottom = (roofBottom - 1.4f * density * scale).coerceAtLeast(acTop + 4.5f * density)
        val acRect = RectF(cx - acHalfW, acTop, cx + acHalfW, acBottom)
        paint.color = Color.rgb(236, 239, 241)
        canvas.drawRoundRect(acRect, 1.3f * density, 1.3f * density, paint)

        paint.color = Color.argb(120, 55, 71, 79)
        val fanR = 1.15f * density * scale
        val acMidY = (acTop + acBottom) / 2f
        canvas.drawCircle(cx - fanR * 1.35f, acMidY, fanR, paint)
        canvas.drawCircle(cx + fanR * 1.35f, acMidY, fanR, paint)

        val rwTop = busBottom - 2.2f * density * scale
        val rwBottom = busBottom - 0.9f * density * scale
        paint.color = Color.rgb(22, 35, 46)
        canvas.drawRoundRect(
            RectF(wsLeft + 0.5f * density, rwTop, wsRight - 0.5f * density, rwBottom),
            0.8f * density,
            0.8f * density,
            paint,
        )

        paint.color = Color.rgb(255, 23, 68)
        val tlW = 2.2f * density * scale
        val tlH = 1.0f * density * scale
        val tlY = busBottom - tlH - 0.25f * density
        canvas.drawRoundRect(
            RectF(busLeft + 1.1f * density, tlY, busLeft + 1.1f * density + tlW, tlY + tlH),
            0.5f * density,
            0.5f * density,
            paint,
        )
        canvas.drawRoundRect(
            RectF(busRight - 1.1f * density - tlW, tlY, busRight - 1.1f * density, tlY + tlH),
            0.5f * density,
            0.5f * density,
            paint,
        )

        return bitmap
    }

    fun createStationIcon(context: Context, selected: Boolean = false): Bitmap {
        val metrics = context.resources.displayMetrics
        val cacheKey = "station_${metrics.densityDpi}_$selected"
        return getOrCreateBitmap(cacheKey) {
            renderStationIcon(metrics.density, metrics.densityDpi, selected)
        }
    }

    private fun renderStationIcon(
        density: Float,
        densityDpi: Int,
        selected: Boolean,
    ): Bitmap {
        val baseDp = if (selected) 26f else 17f
        val sizePx = (baseDp * density).roundToInt().coerceAtLeast(22)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            this.density = densityDpi
        }
        val canvas = Canvas(bitmap)

        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        if (selected) {
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(85, 13, 110, 213)
            canvas.drawCircle(cx, cy, sizePx * 0.48f, paint)
        }

        val r = if (selected) sizePx * 0.36f else sizePx * 0.42f

        paint.style = Paint.Style.FILL
        paint.color = Color.argb(65, 0, 0, 0)
        canvas.drawCircle(cx, cy + density * 0.8f, r, paint)

        paint.color = Color.WHITE
        canvas.drawCircle(cx, cy, r, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (selected) density * 3.0f else density * 2.5f
        paint.color = if (selected) Color.rgb(13, 110, 213) else Color.rgb(216, 67, 21)
        canvas.drawCircle(cx, cy, r - density * 1.25f, paint)

        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, r * (if (selected) 0.36f else 0.30f), paint)

        return bitmap
    }

    /**
     * Renders a compact less-bright dot for stops on the opposite direction of the selected bus line.
     */
    fun createOppositeStationDotIcon(context: Context): Bitmap {
        val metrics = context.resources.displayMetrics
        val cacheKey = "station_opp_dot_${metrics.densityDpi}"
        return getOrCreateBitmap(cacheKey) {
            val density = metrics.density
            val sizePx = (11f * density).roundToInt().coerceAtLeast(14)
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                this.density = metrics.densityDpi
            }
            val canvas = Canvas(bitmap)
            val cx = sizePx / 2f
            val cy = sizePx / 2f
            val r = sizePx * 0.38f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            paint.style = Paint.Style.FILL
            paint.color = Color.argb(48, 0, 0, 0)
            canvas.drawCircle(cx, cy + 0.5f * density, r, paint)

            paint.color = Color.argb(232, 255, 255, 255)
            canvas.drawCircle(cx, cy, r, paint)

            paint.color = Color.rgb(181, 110, 87)
            canvas.drawCircle(cx, cy, r * 0.68f, paint)
            bitmap
        }
    }

    fun createMetroStationIcon(context: Context): Bitmap {
        val metrics = context.resources.displayMetrics
        val cacheKey = "metro_station_${metrics.densityDpi}"
        return getOrCreateBitmap(cacheKey) {
            val density = metrics.density
            val sizePx = (20f * density).roundToInt().coerceAtLeast(24)
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                this.density = metrics.densityDpi
            }
            val canvas = Canvas(bitmap)
            val cx = sizePx / 2f
            val cy = sizePx / 2f
            val half = sizePx * 0.40f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            // Subtle drop shadow
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(72, 0, 0, 0)
            canvas.drawRoundRect(
                RectF(cx - half, cy - half + 0.8f * density, cx + half, cy + half + 0.8f * density),
                4.5f * density,
                4.5f * density,
                paint,
            )

            // Crisp white badge background
            paint.color = Color.WHITE
            val box = RectF(cx - half, cy - half, cx + half, cy + half)
            canvas.drawRoundRect(box, 4.5f * density, 4.5f * density, paint)

            // Taipei Metro teal-blue border
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.0f * density
            paint.color = Color.rgb(0, 112, 189)
            val inset = 1.0f * density
            canvas.drawRoundRect(
                RectF(box.left + inset, box.top + inset, box.right - inset, box.bottom - inset),
                3.8f * density,
                3.8f * density,
                paint,
            )

            // Bold "M" emblem
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(0, 92, 162)
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
                textSize = 9.6f * density
            }
            val baseline = cy - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText("M", cx, baseline, textPaint)
            bitmap
        }
    }

    fun metroExitImageId(badge: String): String = "$IMAGE_METRO_EXIT_PREFIX$badge"

    fun createMetroExitBadgeIcon(context: Context, badge: String): Bitmap {
        val metrics = context.resources.displayMetrics
        val clean = badge.ifBlank { "出" }
        val cacheKey = "metro_exit_${metrics.densityDpi}_$clean"
        return getOrCreateBitmap(cacheKey) {
            val density = metrics.density
            val widthDp = when {
                clean.length >= 3 -> 24f
                clean.length == 2 -> 20f
                else -> 17f
            }
            val heightDp = 17f
            val wPx = (widthDp * density).roundToInt().coerceAtLeast(20)
            val hPx = (heightDp * density).roundToInt().coerceAtLeast(20)
            val bitmap = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888).apply {
                this.density = metrics.densityDpi
            }
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val pad = 1.4f * density
            val corner = 3.8f * density

            // Shadow
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(78, 0, 0, 0)
            canvas.drawRoundRect(
                RectF(pad, pad + 0.7f * density, wPx - pad, hPx - pad + 0.7f * density),
                corner,
                corner,
                paint,
            )

            // White keyline
            paint.color = Color.WHITE
            canvas.drawRoundRect(
                RectF(pad * 0.4f, pad * 0.4f, wPx - pad * 0.4f, hPx - pad * 0.4f),
                corner + 0.6f * density,
                corner + 0.6f * density,
                paint,
            )

            // Iconic Taipei MRT Exit golden-yellow fill
            paint.color = Color.rgb(255, 214, 0)
            canvas.drawRoundRect(
                RectF(pad * 1.25f, pad * 1.25f, wPx - pad * 1.25f, hPx - pad * 1.25f),
                corner,
                corner,
                paint,
            )

            // Dark charcoal border for contrast in light mode
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.9f * density
            paint.color = Color.rgb(38, 50, 56)
            canvas.drawRoundRect(
                RectF(pad * 1.25f, pad * 1.25f, wPx - pad * 1.25f, hPx - pad * 1.25f),
                corner,
                corner,
                paint,
            )

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(20, 26, 33)
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
                textSize = (if (clean.length >= 3) 8.4f else 9.4f) * density
            }
            val cy = hPx / 2f
            val baseline = cy - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(clean, wPx / 2f, baseline, textPaint)
            bitmap
        }
    }

    /**
     * Renders a crisp `>` directional chevron pointing right (0° along a MapLibre line when
     * `symbol-placement` is `"line"`).
     */
    fun createRouteDirectionArrowIcon(context: Context): Bitmap {
        val metrics = context.resources.displayMetrics
        val cacheKey = "route_dir_arrow_${metrics.densityDpi}"
        return getOrCreateBitmap(cacheKey) {
            val density = metrics.density
            val sizePx = (14f * density).roundToInt().coerceAtLeast(18)
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                this.density = metrics.densityDpi
            }
            val canvas = Canvas(bitmap)
            val cx = sizePx / 2f
            val cy = sizePx / 2f
            val halfSpanY = sizePx * 0.28f
            val halfSpanX = sizePx * 0.20f

            val chevronPath = Path().apply {
                moveTo(cx - halfSpanX, cy - halfSpanY)
                lineTo(cx + halfSpanX, cy)
                lineTo(cx - halfSpanX, cy + halfSpanY)
            }

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            // Subtle dark halo for contrast against any line color
            paint.color = Color.argb(120, 0, 0, 0)
            paint.strokeWidth = 3.2f * density
            canvas.drawPath(chevronPath, paint)

            // Crisp white `>` chevron
            paint.color = Color.WHITE
            paint.strokeWidth = 2.0f * density
            canvas.drawPath(chevronPath, paint)
            bitmap
        }
    }

    fun stopClusterImageId(code: String, selected: Boolean): String {
        return "taipei-stop-cluster-$code-${if (selected) 1 else 0}"
    }

    /**
     * Renders a circular stop location badge with its cluster code ("A", "B", "C", ...) centered inside.
     */
    fun createStopClusterIcon(
        context: Context,
        code: String,
        selected: Boolean,
    ): Bitmap {
        val metrics = context.resources.displayMetrics
        val cacheKey = "stop_cluster_${metrics.densityDpi}_${code}_$selected"
        return getOrCreateBitmap(cacheKey) {
            val density = metrics.density
            val baseDp = if (selected) 30f else 24f
            val sizePx = (baseDp * density).roundToInt().coerceAtLeast(28)
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                this.density = metrics.densityDpi
            }
            val canvas = Canvas(bitmap)
            val cx = sizePx / 2f
            val cy = sizePx / 2f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            if (selected) {
                paint.style = Paint.Style.FILL
                paint.color = Color.argb(90, 13, 110, 213)
                canvas.drawCircle(cx, cy, sizePx * 0.48f, paint)
            }

            val r = if (selected) sizePx * 0.38f else sizePx * 0.42f

            // Drop shadow
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(80, 0, 0, 0)
            canvas.drawCircle(cx, cy + 0.9f * density, r + 0.6f * density, paint)

            // Outer white border
            paint.color = Color.WHITE
            canvas.drawCircle(cx, cy, r + 1.4f * density, paint)

            // Inner colored circle
            paint.color = if (selected) {
                Color.rgb(13, 110, 213)
            } else {
                Color.rgb(216, 67, 21)
            }
            canvas.drawCircle(cx, cy, r, paint)

            // Letter code ("A", "B", "C", ...)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
                textSize = (if (selected) 12.5f else 10.5f) * density
            }
            val baseline = cy - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(code, cx, baseline, textPaint)

            bitmap
        }
    }

    /**
     * Builds or retrieves any YouBike station marker bitmaps not yet registered in [registeredIds]
     * so they can be batch-registered via `style.addImages(...)`.
     * Safe to run on `Dispatchers.Default`.
     */
    fun collectMissingYouBikeBitmaps(
        context: Context,
        stations: List<YouBikeStation>,
        selectedStationNo: String?,
        isDarkTheme: Boolean,
        registeredIds: MutableSet<String>,
    ): HashMap<String, Bitmap> {
        val metrics = context.resources.displayMetrics
        val density = metrics.density
        val densityDpi = metrics.densityDpi
        val missing = HashMap<String, Bitmap>()

        for (i in stations.indices) {
            val st = stations[i]
            val isSel = st.stationNo == selectedStationNo
            val imageId = st.markerImageId(selected = isSel, isDarkTheme = isDarkTheme)
            val isNewId = synchronized(registeredIds) { registeredIds.add(imageId) }
            if (isNewId) {
                val cacheKey = "${densityDpi}_$imageId"
                val bmp = getOrCreateBitmap(cacheKey) {
                    renderCompactYouBikeIcon(
                        density = density,
                        densityDpi = densityDpi,
                        station = st,
                        isDarkTheme = isDarkTheme,
                        selected = isSel,
                    )
                }
                missing[imageId] = bmp
            }
        }
        return missing
    }

    /**
     * Compact, text-free YouBike station icon (34dp x 38dp):
     * 1. Main circle (center ~(14.6dp, 22.6dp), radius 9.6dp): colored according to ordinary bikes
     *    and available spaces (`station.colorTier`), showing the ordinary bike count as a bold number.
     * 2. Smaller circle on the bottom-right edge of the main circle (center ~(24.4dp, 29.6dp),
     *    radius 6.0dp): shows the available return spaces count.
     * 3. Electric bikes indicator above the main circle (center y ~6.8dp): shows a lightning bolt
     *    symbol + electric bike count pill above the main circle.
     */
    private fun renderCompactYouBikeIcon(
        density: Float,
        densityDpi: Int,
        station: YouBikeStation,
        isDarkTheme: Boolean,
        selected: Boolean,
    ): Bitmap {
        val widthPx = (34f * density).roundToInt().coerceAtLeast(34)
        val heightPx = (38f * density).roundToInt().coerceAtLeast(38)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).apply {
            this.density = densityDpi
        }
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }

        val tierColor = station.colorTier.badgeArgb
        val mainCx = 14.6f * density
        val mainCy = 22.6f * density
        val mainR = if (selected) 10.6f * density else 9.6f * density

        val edgeCx = 24.4f * density
        val edgeCy = 29.6f * density
        val edgeR = if (selected) 6.6f * density else 6.0f * density

        // 1. Optional selection glow
        if (selected) {
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(
                105,
                Color.red(tierColor),
                Color.green(tierColor),
                Color.blue(tierColor),
            )
            canvas.drawCircle(mainCx, mainCy, mainR + 3.0f * density, paint)
        }

        // 2. Drop shadow for main circle
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(if (isDarkTheme) 125 else 75, 0, 0, 0)
        canvas.drawCircle(mainCx, mainCy + 1.0f * density, mainR + 0.6f * density, paint)

        // 3. Main circle keyline border + tier-colored fill
        paint.color = if (selected) {
            Color.rgb(255, 238, 88)
        } else if (isDarkTheme) {
            Color.rgb(18, 25, 35)
        } else {
            Color.WHITE
        }
        canvas.drawCircle(mainCx, mainCy, mainR + 1.4f * density, paint)

        paint.color = tierColor
        canvas.drawCircle(mainCx, mainCy, mainR, paint)

        // Ordinary bike count inside the main circle (no text words, numbers only)
        val ordText = if (!station.isActive) "-" else station.ordinaryBikes.coerceIn(0, 99).toString()
        textPaint.color = Color.WHITE
        textPaint.textSize = (if (ordText.length >= 2) 9.8f else 10.8f) * density
        val ordBaseline = mainCy - (textPaint.descent() + textPaint.ascent()) * 0.5f
        canvas.drawText(ordText, mainCx, ordBaseline, textPaint)

        // 4. Smaller circle at the bottom-right edge of the main circle for available spaces
        paint.color = Color.argb(if (isDarkTheme) 120 else 70, 0, 0, 0)
        canvas.drawCircle(edgeCx, edgeCy + 0.8f * density, edgeR + 0.5f * density, paint)

        val spaceFillColor = if (isDarkTheme) {
            Color.rgb(23, 32, 44)
        } else {
            Color.rgb(250, 252, 255)
        }
        val spaceRingColor = when {
            !station.isActive -> Color.rgb(120, 144, 156)
            station.emptySpaces <= 0 -> if (isDarkTheme) Color.rgb(159, 168, 218) else Color.rgb(57, 73, 171)
            station.emptySpaces <= 3 -> if (isDarkTheme) Color.rgb(77, 208, 225) else Color.rgb(0, 131, 143)
            else -> if (isDarkTheme) Color.rgb(144, 202, 249) else Color.rgb(30, 104, 184)
        }

        paint.color = spaceRingColor
        canvas.drawCircle(edgeCx, edgeCy, edgeR + 1.2f * density, paint)

        paint.color = spaceFillColor
        canvas.drawCircle(edgeCx, edgeCy, edgeR, paint)

        val spcText = if (!station.isActive) "-" else station.emptySpaces.coerceIn(0, 99).toString()
        textPaint.color = if (isDarkTheme) Color.rgb(237, 242, 248) else Color.rgb(21, 28, 36)
        textPaint.textSize = (if (spcText.length >= 2) 7.2f else 8.0f) * density
        val spcBaseline = edgeCy - (textPaint.descent() + textPaint.ascent()) * 0.5f
        canvas.drawText(spcText, edgeCx, spcBaseline, textPaint)

        // 5. Electric bikes count above the main circle with a lightning bolt symbol
        val elcCount = if (station.isActive) station.electricBikes.coerceIn(0, 99) else 0
        val elcText = elcCount.toString()
        val hasElectric = elcCount > 0

        val pillCy = 6.8f * density
        val pillCx = mainCx + 1.0f * density
        val pillHalfH = 4.6f * density
        val pillHalfW = (if (elcText.length >= 2) 10.6f else 8.8f) * density
        val pillRect = RectF(
            pillCx - pillHalfW,
            pillCy - pillHalfH,
            pillCx + pillHalfW,
            pillCy + pillHalfH,
        )

        // Pill outer border
        paint.color = if (isDarkTheme) Color.rgb(15, 22, 31) else Color.WHITE
        val borderPad = 1.0f * density
        canvas.drawRoundRect(
            RectF(
                pillRect.left - borderPad,
                pillRect.top - borderPad,
                pillRect.right + borderPad,
                pillRect.bottom + borderPad,
            ),
            pillHalfH + borderPad,
            pillHalfH + borderPad,
            paint,
        )

        // Pill background fill
        paint.color = if (hasElectric) {
            if (isDarkTheme) Color.rgb(46, 33, 14) else Color.rgb(255, 244, 214)
        } else {
            if (isDarkTheme) Color.rgb(28, 37, 49) else Color.rgb(236, 240, 245)
        }
        canvas.drawRoundRect(pillRect, pillHalfH, pillHalfH, paint)

        // Lightning bolt icon on the left side of the top pill
        val boltCx = pillRect.left + 4.4f * density
        val boltPath = Path().apply {
            moveTo(boltCx + 0.9f * density, pillCy - 3.3f * density)
            lineTo(boltCx - 2.0f * density, pillCy + 0.3f * density)
            lineTo(boltCx - 0.1f * density, pillCy + 0.3f * density)
            lineTo(boltCx - 1.1f * density, pillCy + 3.4f * density)
            lineTo(boltCx + 2.1f * density, pillCy - 0.4f * density)
            lineTo(boltCx + 0.2f * density, pillCy - 0.4f * density)
            close()
        }
        paint.color = if (hasElectric) {
            if (isDarkTheme) Color.rgb(255, 193, 7) else Color.rgb(239, 108, 0)
        } else {
            if (isDarkTheme) Color.rgb(128, 142, 158) else Color.rgb(135, 149, 165)
        }
        canvas.drawPath(boltPath, paint)

        // Electric bike count on the right side of the lightning bolt
        textPaint.color = if (hasElectric) {
            if (isDarkTheme) Color.rgb(255, 213, 79) else Color.rgb(216, 67, 21)
        } else {
            if (isDarkTheme) Color.rgb(160, 174, 190) else Color.rgb(110, 124, 140)
        }
        textPaint.textSize = 7.4f * density
        val numCenterX = (boltCx + 2.4f * density + pillRect.right - 1.6f * density) * 0.5f
        val elcBaseline = pillCy - (textPaint.descent() + textPaint.ascent()) * 0.5f
        canvas.drawText(elcText, numCenterX, elcBaseline, textPaint)

        return bitmap
    }
}
