package com.example.taipeibus.map

import android.content.Context
import com.example.taipeibus.map.BusMarkerBitmaps.BusVisualVariant
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource

object MapStyleLayerManager {

    const val SOURCE_METRO_STRUCTURES = "taipei-metro-structures-source"
    const val SOURCE_METRO_LINES = "taipei-metro-lines-source"
    const val SOURCE_METRO_STATIONS = "taipei-metro-stations-source"
    const val SOURCE_METRO_EXITS = "taipei-metro-exits-source"

    const val SOURCE_BUSES = "taipei-buses-source"
    const val SOURCE_BUSES_HIGHLIGHTED = "taipei-buses-highlighted-source"
    const val SOURCE_PINNED_ROUTES_LINE = "taipei-pinned-routes-line-source"
    const val SOURCE_OPPOSITE_ROUTE_LINE = "taipei-opposite-route-line-source"
    const val SOURCE_OPPOSITE_ROUTE_STOPS = "taipei-opposite-route-stops-source"
    const val SOURCE_ROUTE_LINE = "taipei-selected-route-line-source"
    const val SOURCE_ROUTE_STOPS = "taipei-selected-route-stops-source"
    const val SOURCE_ALL_BUS_STOPS = "taipei-all-bus-stops-source"
    const val SOURCE_YOUBIKE = "taipei-youbike-source"

    const val LAYER_BUILDING_3D = "building-3d"

    // Metro layers (colored lines at all zooms, zoomed-in station concourse structures, stations, exits)
    const val LAYER_METRO_STRUCTURE_FILL = "taipei-metro-structure-fill-layer"
    const val LAYER_METRO_STRUCTURE_OUTLINE = "taipei-metro-structure-outline-layer"
    const val LAYER_METRO_VT_INDOOR_WALKWAYS = "taipei-metro-vt-indoor-walkways-layer"
    const val LAYER_METRO_LINES_CASING = "taipei-metro-lines-casing-layer"
    const val LAYER_METRO_LINES = "taipei-metro-lines-layer"
    const val LAYER_METRO_STATIONS_ICON = "taipei-metro-stations-icon-layer"
    const val LAYER_METRO_STATIONS_LABEL = "taipei-metro-stations-label-layer"
    const val LAYER_METRO_EXITS = "taipei-metro-exits-layer"

    // Background layer: other buses
    const val LAYER_OTHER_BUSES_ICON = "taipei-other-buses-icon-layer"
    const val LAYER_OTHER_BUSES_LABEL = "taipei-other-buses-label-layer"

    // All bus stops layer (visible when toggled on and zoomed in >= 15.0)
    const val LAYER_ALL_BUS_STOPS_ICON = "taipei-all-bus-stops-icon-layer"
    const val LAYER_ALL_BUS_STOPS_LABEL = "taipei-all-bus-stops-label-layer"

    // YouBike layers (visible when zoomed in >= 13.8, overlap allowed).
    // Badge backgrounds use 50 pre-registered static template sprites; dynamic counts render
    // via native MapLibre SDF symbol text layers so panning/zooming never calls style.addImages().
    const val LAYER_YOUBIKE_STATIONS = "taipei-youbike-stations-layer"
    const val LAYER_YOUBIKE_SPC_TEXT = "taipei-youbike-spc-text-layer"
    const val LAYER_YOUBIKE_ELC_TEXT = "taipei-youbike-elc-text-layer"
    const val LAYER_YOUBIKE_SELECTED = "taipei-youbike-selected-layer"
    const val LAYER_YOUBIKE_SELECTED_SPC_TEXT = "taipei-youbike-selected-spc-text-layer"
    const val LAYER_YOUBIKE_SELECTED_ELC_TEXT = "taipei-youbike-selected-elc-text-layer"

    // Pinned route lines (always visible when pinned and not the currently active selected line)
    const val LAYER_PINNED_ROUTE_CASING = "taipei-pinned-route-casing-layer"
    const val LAYER_PINNED_ROUTE_LINE = "taipei-pinned-route-line-layer"
    const val LAYER_PINNED_ROUTE_ARROWS = "taipei-pinned-route-arrows-layer"

    // Opposite direction of the selected route (rendered BELOW the selected direction, less bright, dots only)
    const val LAYER_OPPOSITE_ROUTE_CASING = "taipei-opposite-route-casing-layer"
    const val LAYER_OPPOSITE_ROUTE_LINE = "taipei-opposite-route-line-layer"
    const val LAYER_OPPOSITE_ROUTE_ARROWS = "taipei-opposite-route-arrows-layer"
    const val LAYER_OPPOSITE_ROUTE_STOPS = "taipei-opposite-route-stops-layer"

    // Foreground layers: selected route line, direction chevrons, & stations (appear IN FRONT of other buses & opposite route)
    const val LAYER_ROUTE_CASING = "taipei-route-line-casing-layer"
    const val LAYER_ROUTE_LINE = "taipei-route-line-layer"
    const val LAYER_ROUTE_ARROWS = "taipei-route-line-arrows-layer"
    const val LAYER_ROUTE_STOPS = "taipei-route-stops-layer"
    const val LAYER_ROUTE_STOPS_LABEL = "taipei-route-stops-label-layer"
    const val LAYER_ROUTE_STOP_SELECTED = "taipei-route-stop-selected-layer"

    private const val BUS_LABEL_MIN_ZOOM = 14.4f
    private const val ROUTE_STOP_LABEL_MIN_ZOOM = 14.4f

    // Topmost layers: same-line opposite buses, same-line buses, pinned buses, and selected bus
    const val LAYER_SAMELINE_OPPOSITE_BUSES_ICON = "taipei-sameline-opposite-buses-icon-layer"
    const val LAYER_SAMELINE_OPPOSITE_BUSES_LABEL = "taipei-sameline-opposite-buses-label-layer"
    const val LAYER_SAMELINE_BUSES_ICON = "taipei-sameline-buses-icon-layer"
    const val LAYER_SAMELINE_BUSES_LABEL = "taipei-sameline-buses-label-layer"
    const val LAYER_PINNED_BUSES_ICON = "taipei-pinned-buses-icon-layer"
    const val LAYER_PINNED_BUSES_LABEL = "taipei-pinned-buses-label-layer"
    const val LAYER_SELECTED_BUS_ICON = "taipei-selected-bus-icon-layer"
    const val LAYER_SELECTED_BUS_LABEL = "taipei-selected-bus-label-layer"

    val HIGHLIGHTED_BUS_CLICK_LAYERS = arrayOf(
        // Icon layers only: labels are offset from the bus position and caused mis-selections.
        LAYER_SELECTED_BUS_ICON,
        LAYER_PINNED_BUSES_ICON,
        LAYER_SAMELINE_BUSES_ICON,
        LAYER_SAMELINE_OPPOSITE_BUSES_ICON,
    )

    val OTHER_BUS_CLICK_LAYERS = arrayOf(
        LAYER_OTHER_BUSES_ICON,
    )

    val ROUTE_LINE_CLICK_LAYERS = arrayOf(
        LAYER_ROUTE_LINE,
        LAYER_ROUTE_CASING,
        LAYER_OPPOSITE_ROUTE_LINE,
        LAYER_OPPOSITE_ROUTE_CASING,
        LAYER_PINNED_ROUTE_LINE,
        LAYER_PINNED_ROUTE_CASING,
    )

    fun updateSelectionLabelZoomThresholds(
        style: Style,
        isStationSelected: Boolean,
        isLineSelected: Boolean,
    ) {
        val busLabelMinZoom = if (isStationSelected) BUS_LABEL_MIN_ZOOM else 0f
        style.getLayer(LAYER_SAMELINE_BUSES_LABEL)?.minZoom = busLabelMinZoom
        style.getLayer(LAYER_SAMELINE_OPPOSITE_BUSES_LABEL)?.minZoom = busLabelMinZoom

        val stopLabelMinZoom = if (isLineSelected) ROUTE_STOP_LABEL_MIN_ZOOM else 0f
        style.getLayer(LAYER_ROUTE_STOPS_LABEL)?.minZoom = stopLabelMinZoom
    }

    /**
     * Toggles visibility of ONLY the unselected/unpinned "other" buses layer.
     * Selected and pinned buses/lines remain visible even when [isBusEnabled] is false.
     */
    fun updateBusLayersVisibility(style: Style, isBusEnabled: Boolean) {
        val vis = if (isBusEnabled) Property.VISIBLE else Property.NONE
        style.getLayer(LAYER_OTHER_BUSES_ICON)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_OTHER_BUSES_LABEL)?.setProperties(PropertyFactory.visibility(vis))
    }

    fun updateAllBusStopsLayersVisibility(style: Style, isAllBusStopsEnabled: Boolean) {
        val vis = if (isAllBusStopsEnabled) Property.VISIBLE else Property.NONE
        style.getLayer(LAYER_ALL_BUS_STOPS_ICON)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_ALL_BUS_STOPS_LABEL)?.setProperties(PropertyFactory.visibility(vis))
    }

    fun updateYouBikeLayersVisibility(style: Style, isYouBikeEnabled: Boolean) {
        val vis = if (isYouBikeEnabled) Property.VISIBLE else Property.NONE
        style.getLayer(LAYER_YOUBIKE_STATIONS)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_YOUBIKE_SPC_TEXT)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_YOUBIKE_ELC_TEXT)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_YOUBIKE_SELECTED)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_YOUBIKE_SELECTED_SPC_TEXT)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_YOUBIKE_SELECTED_ELC_TEXT)?.setProperties(PropertyFactory.visibility(vis))
    }

    fun updateMetroLayersVisibility(style: Style, isMetroEnabled: Boolean) {
        val vis = if (isMetroEnabled) Property.VISIBLE else Property.NONE
        val customMetroLayers = arrayOf(
            LAYER_METRO_STRUCTURE_FILL,
            LAYER_METRO_STRUCTURE_OUTLINE,
            LAYER_METRO_VT_INDOOR_WALKWAYS,
            LAYER_METRO_LINES_CASING,
            LAYER_METRO_LINES,
            LAYER_METRO_STATIONS_ICON,
            LAYER_METRO_STATIONS_LABEL,
            LAYER_METRO_EXITS,
        )
        for (layerId in customMetroLayers) {
            style.getLayer(layerId)?.setProperties(PropertyFactory.visibility(vis))
        }

        // Base style unnumbered subway dashed tunnels & generic metro entrances are superseded by custom colored MRT layers
        style.getLayer("tunnel_transit_rail")
            ?.setProperties(PropertyFactory.visibility(Property.NONE))
        style.getLayer("tunnel_transit_rail_hatching")
            ?.setProperties(PropertyFactory.visibility(Property.NONE))
        style.getLayer("poi_metro_entrance")
            ?.setProperties(PropertyFactory.visibility(Property.NONE))

        // Surface/elevated light rail lines in base vector tiles follow the Metro visibility toggle
        val baseSurfaceTransitLayers = arrayOf(
            "road_transit_rail",
            "road_transit_rail_hatching",
            "bridge_transit_rail",
            "bridge_transit_rail_hatching",
        )
        for (layerId in baseSurfaceTransitLayers) {
            style.getLayer(layerId)?.setProperties(PropertyFactory.visibility(vis))
        }

        // Filter base poi_transit so heavy rail (TRA/THSR) & airports stay visible while subway is rendered by LAYER_METRO_STATIONS
        val poiTransit = style.getLayer("poi_transit") as? SymbolLayer
        if (poiTransit != null) {
            val excludedSubclasses = if (isMetroEnabled) {
                arrayOf("subway")
            } else {
                arrayOf("subway", "light_rail")
            }
            poiTransit.setFilter(
                Expression.all(
                    Expression.match(
                        Expression.get("class"),
                        Expression.literal(arrayOf("airport", "railway", "rail")),
                        Expression.literal(true),
                        Expression.literal(false),
                    ),
                    Expression.not(
                        Expression.match(
                            Expression.get("subclass"),
                            Expression.literal(excludedSubclasses),
                            Expression.literal(true),
                            Expression.literal(false),
                        ),
                    ),
                ),
            )
        }
    }

    fun ensureMetroExitBadgeImages(
        context: Context,
        style: Style,
        badges: Set<String>,
    ) {
        for (badge in badges) {
            if (badge.isBlank()) continue
            val imageId = BusMarkerBitmaps.metroExitImageId(badge)
            if (runCatching { style.getImage(imageId) }.getOrNull() == null) {
                style.addImage(
                    imageId,
                    BusMarkerBitmaps.createMetroExitBadgeIcon(context, badge),
                )
            }
        }
    }

    fun apply3dBuildingSettingsToStyle(
        style: Style,
        enabled: Boolean,
        opacityPercent: Int,
        heightScalePercent: Int,
    ) {
        val buildingLayer = style.getLayer(LAYER_BUILDING_3D) as? FillExtrusionLayer ?: return
        val vis = if (enabled) Property.VISIBLE else Property.NONE
        val opacity = (opacityPercent / 100f).coerceIn(0.15f, 1.0f)
        val scale = (heightScalePercent / 100f).coerceIn(0.3f, 2.5f)

        buildingLayer.setProperties(
            PropertyFactory.visibility(vis),
            PropertyFactory.fillExtrusionOpacity(opacity),
            PropertyFactory.fillExtrusionHeight(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.zoom(),
                    Expression.stop(13.5f, 0f),
                    Expression.stop(
                        14.2f,
                        Expression.product(
                            Expression.get("render_height"),
                            Expression.literal(scale),
                        ),
                    ),
                ),
            ),
            PropertyFactory.fillExtrusionBase(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.zoom(),
                    Expression.stop(13.5f, 0f),
                    Expression.stop(
                        14.2f,
                        Expression.product(
                            Expression.get("render_min_height"),
                            Expression.literal(scale),
                        ),
                    ),
                ),
            ),
        )
    }

    /**
     * Configures the MapLibre z-order hierarchy so that:
     * 1. `other-buses` (tier 0) render at the bottom of the transit stack (controlled by `isBusEnabled`).
     * 2. `youbike-stations` and `youbike-selected` render compact text-free icons.
     * 3. `pinned-route-line` renders pinned bus lines that are not currently selected.
     * 4. `opposite-route-line` and `opposite-route-stops` render BELOW the primary selected route in a less-bright color with dots only.
     * 5. `selected-route-line` (with `>` directional chevrons) and `selected-route-stops` render IN FRONT of `other-buses` and `opposite-route-line`.
     * 6. `sameline-opposite-buses` (tier 1), `sameline-buses` (tier 2), `pinned-buses` (tier 3), and `selected-bus` (tier 4)
     *    render at the very front and stay visible regardless of `isBusEnabled`.
     */
    fun setupTransitSourcesAndLayers(
        context: Context,
        style: Style,
        isDarkTheme: Boolean,
        isBusEnabled: Boolean,
        isAllBusStopsEnabled: Boolean,
        isYouBikeEnabled: Boolean,
        isMetroEnabled: Boolean,
        is3dBuildingsEnabled: Boolean,
        building3dOpacityPercent: Int,
        building3dHeightScalePercent: Int,
    ) {
        apply3dBuildingSettingsToStyle(
            style = style,
            enabled = is3dBuildingsEnabled,
            opacityPercent = building3dOpacityPercent,
            heightScalePercent = building3dHeightScalePercent,
        )

        style.addImage(
            BusMarkerBitmaps.IMAGE_BUS_NORMAL,
            BusMarkerBitmaps.createTopViewBusIcon(context, BusVisualVariant.NORMAL),
        )
        style.addImage(
            BusMarkerBitmaps.IMAGE_BUS_SAME_LINE_OPPOSITE,
            BusMarkerBitmaps.createTopViewBusIcon(context, BusVisualVariant.SAME_LINE_OPPOSITE),
        )
        style.addImage(
            BusMarkerBitmaps.IMAGE_BUS_SAME_LINE,
            BusMarkerBitmaps.createTopViewBusIcon(context, BusVisualVariant.SAME_LINE),
        )
        style.addImage(
            BusMarkerBitmaps.IMAGE_BUS_PINNED,
            BusMarkerBitmaps.createTopViewBusIcon(context, BusVisualVariant.PINNED),
        )
        style.addImage(
            BusMarkerBitmaps.IMAGE_BUS_SELECTED,
            BusMarkerBitmaps.createTopViewBusIcon(context, BusVisualVariant.SELECTED),
        )
        style.addImage(
            BusMarkerBitmaps.IMAGE_STATION,
            BusMarkerBitmaps.createStationIcon(context, selected = false),
        )
        style.addImage(
            BusMarkerBitmaps.IMAGE_STATION_SELECTED,
            BusMarkerBitmaps.createStationIcon(context, selected = true),
        )
        style.addImage(
            BusMarkerBitmaps.IMAGE_STATION_OPPOSITE_DOT,
            BusMarkerBitmaps.createOppositeStationDotIcon(context),
        )
        style.addImage(
            BusMarkerBitmaps.IMAGE_ROUTE_DIRECTION_ARROW,
            BusMarkerBitmaps.createRouteDirectionArrowIcon(context),
        )
        style.addImage(
            BusMarkerBitmaps.IMAGE_METRO_STATION,
            BusMarkerBitmaps.createMetroStationIcon(context),
        )
        val commonExitBadges = buildSet {
            add("出")
            for (n in 1..12) add(n.toString())
            add("2A")
            add("3A")
            for (n in 1..8) add("M$n")
            for (n in 1..11) add("R$n")
            for (n in 1..28) add("Y$n")
            add("Y1A")
            for (n in 1..10) add("Z$n")
            for (n in 1..12) add("K$n")
        }
        ensureMetroExitBadgeImages(context, style, commonExitBadges)
        for (ch in 'A'..'Z') {
            val code = ch.toString()
            style.addImage(
                BusMarkerBitmaps.stopClusterImageId(code, selected = false),
                BusMarkerBitmaps.createStopClusterIcon(context, code, selected = false),
            )
            style.addImage(
                BusMarkerBitmaps.stopClusterImageId(code, selected = true),
                BusMarkerBitmaps.createStopClusterIcon(context, code, selected = true),
            )
        }
        style.addImages(BusMarkerBitmaps.createAllYouBikeTemplateBitmaps(context, isDarkTheme))

        // Keep maxZoom=15 on buses and maxZoom=14 on YouBike/stations so MapLibre frustum-culls
        // off-screen symbols tightly when zoomed in (lowering maxZoom to 13 increased RenderThread
        // CPU by +22% due to oversized tiles). Reduce tile buffer to 32 (from default 128) and
        // cap line sources at maxZoom=14 (matching openmaptiles) instead of default maxZoom=18.
        val busSourceOptions = GeoJsonOptions().withCluster(false).withMaxZoom(15).withBuffer(32)
        val youBikeSourceOptions = GeoJsonOptions().withCluster(false).withMaxZoom(14).withBuffer(32)
        val stationSourceOptions = GeoJsonOptions().withCluster(false).withMaxZoom(14).withBuffer(32)
        val routeLineSourceOptions = GeoJsonOptions()
            .withCluster(false)
            .withMaxZoom(14)
            .withBuffer(32)
            .withTolerance(0.5f)
        val metroStructureOptions = GeoJsonOptions()
            .withCluster(false)
            .withMaxZoom(15)
            .withBuffer(32)
            .withTolerance(0.5f)

        if (style.getSource(SOURCE_METRO_STRUCTURES) == null) {
            style.addSource(GeoJsonSource(SOURCE_METRO_STRUCTURES, metroStructureOptions))
        }
        if (style.getSource(SOURCE_METRO_LINES) == null) {
            style.addSource(GeoJsonSource(SOURCE_METRO_LINES, routeLineSourceOptions))
        }
        if (style.getSource(SOURCE_METRO_STATIONS) == null) {
            style.addSource(GeoJsonSource(SOURCE_METRO_STATIONS, stationSourceOptions))
        }
        if (style.getSource(SOURCE_METRO_EXITS) == null) {
            style.addSource(GeoJsonSource(SOURCE_METRO_EXITS, stationSourceOptions))
        }

        if (style.getSource(SOURCE_BUSES) == null) {
            style.addSource(GeoJsonSource(SOURCE_BUSES, busSourceOptions))
        }
        if (style.getSource(SOURCE_BUSES_HIGHLIGHTED) == null) {
            style.addSource(GeoJsonSource(SOURCE_BUSES_HIGHLIGHTED, busSourceOptions))
        }
        if (style.getSource(SOURCE_PINNED_ROUTES_LINE) == null) {
            style.addSource(GeoJsonSource(SOURCE_PINNED_ROUTES_LINE, routeLineSourceOptions))
        }
        if (style.getSource(SOURCE_OPPOSITE_ROUTE_LINE) == null) {
            style.addSource(GeoJsonSource(SOURCE_OPPOSITE_ROUTE_LINE, routeLineSourceOptions))
        }
        if (style.getSource(SOURCE_OPPOSITE_ROUTE_STOPS) == null) {
            style.addSource(GeoJsonSource(SOURCE_OPPOSITE_ROUTE_STOPS, stationSourceOptions))
        }
        if (style.getSource(SOURCE_ROUTE_LINE) == null) {
            style.addSource(GeoJsonSource(SOURCE_ROUTE_LINE, routeLineSourceOptions))
        }
        if (style.getSource(SOURCE_ROUTE_STOPS) == null) {
            style.addSource(GeoJsonSource(SOURCE_ROUTE_STOPS, stationSourceOptions))
        }
        if (style.getSource(SOURCE_ALL_BUS_STOPS) == null) {
            style.addSource(GeoJsonSource(SOURCE_ALL_BUS_STOPS, stationSourceOptions))
        }
        if (style.getSource(SOURCE_YOUBIKE) == null) {
            style.addSource(GeoJsonSource(SOURCE_YOUBIKE, youBikeSourceOptions))
        }

        val labelHaloColor = if (isDarkTheme) "#111722" else "#FFFFFF"
        val otherBusLabelColor = if (isDarkTheme) "#90CAF9" else "#0A3D7A"
        val stopLabelColor = if (isDarkTheme) "#F1F5F9" else "#1E293B"
        val otherBusVis = if (isBusEnabled) Property.VISIBLE else Property.NONE
        val youBikeVis = if (isYouBikeEnabled) Property.VISIBLE else Property.NONE
        val metroVis = if (isMetroEnabled) Property.VISIBLE else Property.NONE

        // 0. Taipei Metro Layers (Station Concourse/Corridor Structures, Colored Lines at ALL zooms, Stations, Numbered Exits)
        setupMetroLayers(
            style = style,
            isDarkTheme = isDarkTheme,
            metroVis = metroVis,
            labelHaloColor = labelHaloColor,
        )
        updateMetroLayersVisibility(style, isMetroEnabled)

        // 1. Background: Buses of OTHER lines (tier == 0)
        if (style.getLayer(LAYER_OTHER_BUSES_ICON) == null) {
            val otherIconLayer = SymbolLayer(LAYER_OTHER_BUSES_ICON, SOURCE_BUSES).withProperties(
                PropertyFactory.visibility(otherBusVis),
                PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_BUS_NORMAL),
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10, 0.40f),
                        Expression.stop(13, 0.58f),
                        Expression.stop(15, 0.78f),
                        Expression.stop(17, 0.96f),
                    ),
                ),
                PropertyFactory.iconRotate(Expression.get(GeoJsonSerializer.PROP_AZIMUTH)),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )
            style.addLayer(otherIconLayer)
        }

        if (style.getLayer(LAYER_OTHER_BUSES_LABEL) == null) {
            val otherLabelLayer = SymbolLayer(LAYER_OTHER_BUSES_LABEL, SOURCE_BUSES).withProperties(
                PropertyFactory.visibility(otherBusVis),
                PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_ROUTE_NAME)),
                PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                PropertyFactory.textSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(14.4f, 10f),
                        Expression.stop(16.5f, 12.5f),
                    ),
                ),
                PropertyFactory.textOffset(arrayOf(0f, 1.45f)),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                PropertyFactory.textColor(otherBusLabelColor),
                PropertyFactory.textHaloColor(labelHaloColor),
                PropertyFactory.textHaloWidth(1.6f),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true),
            )
            otherLabelLayer.minZoom = 14.4f
            style.addLayer(otherLabelLayer)
        }

        // 1b. All Bus Stops Layer (visible only when toggled on and zoomed in >= 15.0)
        val allBusStopsVis = if (isAllBusStopsEnabled) Property.VISIBLE else Property.NONE
        if (style.getLayer(LAYER_ALL_BUS_STOPS_ICON) == null) {
            val allStopsIconLayer = SymbolLayer(LAYER_ALL_BUS_STOPS_ICON, SOURCE_ALL_BUS_STOPS)
                .withProperties(
                    PropertyFactory.visibility(allBusStopsVis),
                    PropertyFactory.iconImage(Expression.get(GeoJsonSerializer.PROP_STOP_ICON)),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(15.0f, 0.70f),
                            Expression.stop(17.0f, 0.96f),
                        ),
                    ),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
            allStopsIconLayer.minZoom = 15.0f
            style.addLayer(allStopsIconLayer)
        }
        if (style.getLayer(LAYER_ALL_BUS_STOPS_LABEL) == null) {
            val allStopsLabelLayer = SymbolLayer(LAYER_ALL_BUS_STOPS_LABEL, SOURCE_ALL_BUS_STOPS)
                .withProperties(
                    PropertyFactory.visibility(allBusStopsVis),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_STOP_LABEL)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textSize(10.5f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.15f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(stopLabelColor),
                    PropertyFactory.textHaloColor(labelHaloColor),
                    PropertyFactory.textHaloWidth(1.5f),
                    PropertyFactory.textOptional(true),
                )
            allStopsLabelLayer.minZoom = 15.4f
            style.addLayer(allStopsLabelLayer)
        }

        // 2. YouBike 2.0 / 2.0E Stations Layers (static template sprites + native SDF count text).
        // Template bitmap is 34dp x 38dp anchored at center (17dp, 19dp):
        //   - Main circle (ord): (14.6, 22.6) -> delta (-2.4, +3.6)dp, base textSize = 9.6dp -> offset (-0.25, +0.375)em
        //   - Return spaces circle (spc): (24.4, 29.6) -> delta (+7.4, +10.6)dp, base textSize = 7.6dp -> offset (+0.9737, +1.3947)em
        //   - Top electric pill (elc): (18.2, 6.8) -> delta (+1.2, -12.2)dp, base textSize = 7.4dp -> offset (+0.1622, -1.6486)em
        // Because textSize interpolates with the exact same zoom scale factor `s` as iconSize
        // (13.8 -> 0.72, 15.5 -> 0.88, 17.0 -> 1.02; selected -> 1.12), constant em offsets stay
        // pixel-locked to each circle/pill center across every zoom level.
        val spcTextColor = if (isDarkTheme) "#EDF2F8" else "#151C24"
        val elcTextColorExpr = Expression.match(
            Expression.get(GeoJsonSerializer.PROP_YB_HAS_ELC),
            Expression.literal(if (isDarkTheme) "#A0AEBE" else "#6E7C8C"),
            Expression.stop(1, Expression.literal(if (isDarkTheme) "#FFD54F" else "#D84315")),
        )
        val unselectedYbFilter = Expression.eq(
            Expression.get(GeoJsonSerializer.PROP_YB_SELECTED),
            Expression.literal(0),
        )
        val selectedYbFilter = Expression.eq(
            Expression.get(GeoJsonSerializer.PROP_YB_SELECTED),
            Expression.literal(1),
        )

        if (style.getLayer(LAYER_YOUBIKE_STATIONS) == null) {
            val youBikeLayer = SymbolLayer(LAYER_YOUBIKE_STATIONS, SOURCE_YOUBIKE)
                .withProperties(
                    PropertyFactory.visibility(youBikeVis),
                    PropertyFactory.iconImage(Expression.get(GeoJsonSerializer.PROP_YB_ICON)),
                    PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(13.8f, 0.72f),
                            Expression.stop(15.5f, 0.88f),
                            Expression.stop(17.0f, 1.02f),
                        ),
                    ),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconPadding(0f),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_YB_ORD)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_CENTER),
                    PropertyFactory.textSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(13.8f, 6.912f),
                            Expression.stop(15.5f, 8.448f),
                            Expression.stop(17.0f, 9.792f),
                        ),
                    ),
                    PropertyFactory.textOffset(arrayOf(-0.25f, 0.375f)),
                    PropertyFactory.textColor("#FFFFFF"),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                    PropertyFactory.textPadding(0f),
                )
                .withFilter(unselectedYbFilter)
            youBikeLayer.minZoom = 13.8f
            style.addLayer(youBikeLayer)
        }

        if (style.getLayer(LAYER_YOUBIKE_SPC_TEXT) == null) {
            val youBikeSpcLayer = SymbolLayer(LAYER_YOUBIKE_SPC_TEXT, SOURCE_YOUBIKE)
                .withProperties(
                    PropertyFactory.visibility(youBikeVis),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_YB_SPC)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_CENTER),
                    PropertyFactory.textSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(13.8f, 5.472f),
                            Expression.stop(15.5f, 6.688f),
                            Expression.stop(17.0f, 7.752f),
                        ),
                    ),
                    PropertyFactory.textOffset(arrayOf(0.9737f, 1.3947f)),
                    PropertyFactory.textColor(spcTextColor),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                    PropertyFactory.textPadding(0f),
                )
                .withFilter(unselectedYbFilter)
            youBikeSpcLayer.minZoom = 13.8f
            style.addLayer(youBikeSpcLayer)
        }

        if (style.getLayer(LAYER_YOUBIKE_ELC_TEXT) == null) {
            val youBikeElcLayer = SymbolLayer(LAYER_YOUBIKE_ELC_TEXT, SOURCE_YOUBIKE)
                .withProperties(
                    PropertyFactory.visibility(youBikeVis),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_YB_ELC)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_CENTER),
                    PropertyFactory.textSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(13.8f, 5.328f),
                            Expression.stop(15.5f, 6.512f),
                            Expression.stop(17.0f, 7.548f),
                        ),
                    ),
                    PropertyFactory.textOffset(arrayOf(0.1622f, -1.6486f)),
                    PropertyFactory.textColor(elcTextColorExpr),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                    PropertyFactory.textPadding(0f),
                )
                .withFilter(unselectedYbFilter)
            youBikeElcLayer.minZoom = 13.8f
            style.addLayer(youBikeElcLayer)
        }

        if (style.getLayer(LAYER_YOUBIKE_SELECTED) == null) {
            val youBikeSelectedLayer = SymbolLayer(LAYER_YOUBIKE_SELECTED, SOURCE_YOUBIKE)
                .withProperties(
                    PropertyFactory.visibility(youBikeVis),
                    PropertyFactory.iconImage(Expression.get(GeoJsonSerializer.PROP_YB_ICON)),
                    PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
                    PropertyFactory.iconSize(1.12f),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconPadding(0f),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_YB_ORD)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_CENTER),
                    PropertyFactory.textSize(10.752f),
                    PropertyFactory.textOffset(arrayOf(-0.25f, 0.375f)),
                    PropertyFactory.textColor("#FFFFFF"),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                    PropertyFactory.textPadding(0f),
                )
                .withFilter(selectedYbFilter)
            youBikeSelectedLayer.minZoom = 13.5f
            style.addLayer(youBikeSelectedLayer)
        }

        if (style.getLayer(LAYER_YOUBIKE_SELECTED_SPC_TEXT) == null) {
            val youBikeSelectedSpcLayer = SymbolLayer(LAYER_YOUBIKE_SELECTED_SPC_TEXT, SOURCE_YOUBIKE)
                .withProperties(
                    PropertyFactory.visibility(youBikeVis),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_YB_SPC)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_CENTER),
                    PropertyFactory.textSize(8.512f),
                    PropertyFactory.textOffset(arrayOf(0.9737f, 1.3947f)),
                    PropertyFactory.textColor(spcTextColor),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                    PropertyFactory.textPadding(0f),
                )
                .withFilter(selectedYbFilter)
            youBikeSelectedSpcLayer.minZoom = 13.5f
            style.addLayer(youBikeSelectedSpcLayer)
        }

        if (style.getLayer(LAYER_YOUBIKE_SELECTED_ELC_TEXT) == null) {
            val youBikeSelectedElcLayer = SymbolLayer(LAYER_YOUBIKE_SELECTED_ELC_TEXT, SOURCE_YOUBIKE)
                .withProperties(
                    PropertyFactory.visibility(youBikeVis),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_YB_ELC)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_CENTER),
                    PropertyFactory.textSize(8.288f),
                    PropertyFactory.textOffset(arrayOf(0.1622f, -1.6486f)),
                    PropertyFactory.textColor(elcTextColorExpr),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                    PropertyFactory.textPadding(0f),
                )
                .withFilter(selectedYbFilter)
            youBikeSelectedElcLayer.minZoom = 13.5f
            style.addLayer(youBikeSelectedElcLayer)
        }

        // 3. Pinned Route Lines (always visible when pinned and not the currently active selected line)
        if (style.getLayer(LAYER_PINNED_ROUTE_CASING) == null) {
            val pinnedCasing =
                LineLayer(LAYER_PINNED_ROUTE_CASING, SOURCE_PINNED_ROUTES_LINE).withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.lineColor(if (isDarkTheme) "#120A1A" else "#FFFFFF"),
                    PropertyFactory.lineWidth(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(11, 5f),
                            Expression.stop(16, 9f),
                        ),
                    ),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    PropertyFactory.lineOpacity(0.86f),
                )
            style.addLayer(pinnedCasing)
        }

        if (style.getLayer(LAYER_PINNED_ROUTE_LINE) == null) {
            val pinnedLine =
                LineLayer(LAYER_PINNED_ROUTE_LINE, SOURCE_PINNED_ROUTES_LINE).withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.lineColor(if (isDarkTheme) "#7C4DFF" else "#651FFF"),
                    PropertyFactory.lineWidth(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(11, 3.2f),
                            Expression.stop(16, 5.6f),
                        ),
                    ),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    PropertyFactory.lineOpacity(0.86f),
                )
            style.addLayer(pinnedLine)
        }

        if (style.getLayer(LAYER_PINNED_ROUTE_ARROWS) == null) {
            val pinnedArrows =
                SymbolLayer(LAYER_PINNED_ROUTE_ARROWS, SOURCE_PINNED_ROUTES_LINE).withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                    PropertyFactory.symbolSpacing(95f),
                    PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_ROUTE_DIRECTION_ARROW),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(12, 0.65f),
                            Expression.stop(16, 0.90f),
                        ),
                    ),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
            pinnedArrows.minZoom = 12f
            style.addLayer(pinnedArrows)
        }

        // 4. Opposite Direction of Selected Bus Line (rendered BELOW primary selected route, same hue family but less bright)
        if (style.getLayer(LAYER_OPPOSITE_ROUTE_CASING) == null) {
            val oppCasing =
                LineLayer(LAYER_OPPOSITE_ROUTE_CASING, SOURCE_OPPOSITE_ROUTE_LINE).withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.lineColor(if (isDarkTheme) "#0D1520" else "#FFFFFF"),
                    PropertyFactory.lineWidth(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(11, 4.2f),
                            Expression.stop(16, 7.6f),
                        ),
                    ),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    PropertyFactory.lineOpacity(0.68f),
                )
            style.addLayer(oppCasing)
        }

        if (style.getLayer(LAYER_OPPOSITE_ROUTE_LINE) == null) {
            val oppLine =
                LineLayer(LAYER_OPPOSITE_ROUTE_LINE, SOURCE_OPPOSITE_ROUTE_LINE).withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.lineColor(if (isDarkTheme) "#A86852" else "#B56E57"),
                    PropertyFactory.lineWidth(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(11, 2.6f),
                            Expression.stop(16, 4.8f),
                        ),
                    ),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    PropertyFactory.lineOpacity(0.70f),
                )
            style.addLayer(oppLine)
        }

        if (style.getLayer(LAYER_OPPOSITE_ROUTE_ARROWS) == null) {
            val oppArrows =
                SymbolLayer(LAYER_OPPOSITE_ROUTE_ARROWS, SOURCE_OPPOSITE_ROUTE_LINE).withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                    PropertyFactory.symbolSpacing(105f),
                    PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_ROUTE_DIRECTION_ARROW),
                    PropertyFactory.iconOpacity(0.75f),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(12, 0.58f),
                            Expression.stop(16, 0.82f),
                        ),
                    ),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
            oppArrows.minZoom = 12f
            style.addLayer(oppArrows)
        }

        if (style.getLayer(LAYER_OPPOSITE_ROUTE_STOPS) == null) {
            val oppStops =
                SymbolLayer(LAYER_OPPOSITE_ROUTE_STOPS, SOURCE_OPPOSITE_ROUTE_STOPS).withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_STATION_OPPOSITE_DOT),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(11, 0.68f),
                            Expression.stop(15, 0.96f),
                        ),
                    ),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
            style.addLayer(oppStops)
        }

        // 5. Primary Foreground: Selected Bus Line, Directional Arrows, & Stations
        if (style.getLayer(LAYER_ROUTE_CASING) == null) {
            val casingLayer = LineLayer(LAYER_ROUTE_CASING, SOURCE_ROUTE_LINE).withProperties(
                PropertyFactory.visibility(Property.VISIBLE),
                PropertyFactory.lineColor(if (isDarkTheme) "#0D1520" else "#FFFFFF"),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(11, 6f),
                        Expression.stop(16, 11f),
                    ),
                ),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineOpacity(0.94f),
            )
            style.addLayer(casingLayer)
        }

        if (style.getLayer(LAYER_ROUTE_LINE) == null) {
            val routeLayer = LineLayer(LAYER_ROUTE_LINE, SOURCE_ROUTE_LINE).withProperties(
                PropertyFactory.visibility(Property.VISIBLE),
                PropertyFactory.lineColor(if (isDarkTheme) "#F46838" else "#F25C2A"),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(11, 3.8f),
                        Expression.stop(16, 6.8f),
                    ),
                ),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineOpacity(0.90f),
            )
            style.addLayer(routeLayer)
        }

        if (style.getLayer(LAYER_ROUTE_ARROWS) == null) {
            val routeArrows = SymbolLayer(LAYER_ROUTE_ARROWS, SOURCE_ROUTE_LINE).withProperties(
                PropertyFactory.visibility(Property.VISIBLE),
                PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                PropertyFactory.symbolSpacing(85f),
                PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_ROUTE_DIRECTION_ARROW),
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(11, 0.65f),
                        Expression.stop(15, 0.92f),
                        Expression.stop(17, 1.08f),
                    ),
                ),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )
            style.addLayer(routeArrows)
        }

        if (style.getLayer(LAYER_ROUTE_STOPS) == null) {
            val stopsLayer = SymbolLayer(LAYER_ROUTE_STOPS, SOURCE_ROUTE_STOPS)
                .withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.iconImage(Expression.get(GeoJsonSerializer.PROP_STOP_ICON)),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(11, 0.72f),
                            Expression.stop(15, 1.05f),
                        ),
                    ),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
                .withFilter(
                    Expression.eq(
                        Expression.get(GeoJsonSerializer.PROP_STOP_SELECTED),
                        Expression.literal(0),
                    ),
                )
            style.addLayer(stopsLayer)
        }

        if (style.getLayer(LAYER_ROUTE_STOPS_LABEL) == null) {
            val stopsLabelLayer = SymbolLayer(LAYER_ROUTE_STOPS_LABEL, SOURCE_ROUTE_STOPS)
                .withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_STOP_LABEL)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textSize(11.5f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.15f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(stopLabelColor),
                    PropertyFactory.textHaloColor(labelHaloColor),
                    PropertyFactory.textHaloWidth(1.6f),
                    PropertyFactory.textOptional(true),
                )
                .withFilter(
                    Expression.eq(
                        Expression.get(GeoJsonSerializer.PROP_STOP_SELECTED),
                        Expression.literal(0),
                    ),
                )
            style.addLayer(stopsLabelLayer)
        }

        if (style.getLayer(LAYER_ROUTE_STOP_SELECTED) == null) {
            val selectedStopLayer = SymbolLayer(LAYER_ROUTE_STOP_SELECTED, SOURCE_ROUTE_STOPS)
                .withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.iconImage(Expression.get(GeoJsonSerializer.PROP_STOP_ICON)),
                    PropertyFactory.iconSize(1.15f),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_STOP_LABEL)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textSize(13f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.25f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(if (isDarkTheme) "#64B5F6" else "#0D6ED5"),
                    PropertyFactory.textHaloColor(labelHaloColor),
                    PropertyFactory.textHaloWidth(2.0f),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                )
                .withFilter(
                    Expression.eq(
                        Expression.get(GeoJsonSerializer.PROP_STOP_SELECTED),
                        Expression.literal(1),
                    ),
                )
            style.addLayer(selectedStopLayer)
        }

        // 6. Topmost Foreground: Same-line Opposite, Same-line, Pinned, and Selected buses
        addHighlightedBusTierLayers(
            style = style,
            isDarkTheme = isDarkTheme,
            labelHaloColor = labelHaloColor,
        )
    }

    private fun addHighlightedBusTierLayers(
        style: Style,
        isDarkTheme: Boolean,
        labelHaloColor: String,
    ) {
        if (style.getLayer(LAYER_SAMELINE_OPPOSITE_BUSES_ICON) == null) {
            val oppSameLineIcon =
                SymbolLayer(LAYER_SAMELINE_OPPOSITE_BUSES_ICON, SOURCE_BUSES_HIGHLIGHTED)
                    .withProperties(
                        PropertyFactory.visibility(Property.VISIBLE),
                        PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_BUS_SAME_LINE_OPPOSITE),
                        PropertyFactory.iconSize(
                            Expression.interpolate(
                                Expression.linear(),
                                Expression.zoom(),
                                Expression.stop(10, 0.48f),
                                Expression.stop(13, 0.66f),
                                Expression.stop(15, 0.84f),
                                Expression.stop(17, 1.02f),
                            ),
                        ),
                        PropertyFactory.iconRotate(Expression.get(GeoJsonSerializer.PROP_AZIMUTH)),
                        PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                    )
                    .withFilter(
                        Expression.eq(
                            Expression.get(GeoJsonSerializer.PROP_TIER),
                            Expression.literal(GeoJsonSerializer.TIER_SAME_LINE_OPPOSITE),
                        ),
                    )
            style.addLayer(oppSameLineIcon)
        }

        if (style.getLayer(LAYER_SAMELINE_OPPOSITE_BUSES_LABEL) == null) {
            val oppSameLineLabel =
                SymbolLayer(LAYER_SAMELINE_OPPOSITE_BUSES_LABEL, SOURCE_BUSES_HIGHLIGHTED)
                    .withProperties(
                        PropertyFactory.visibility(Property.VISIBLE),
                        PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_ROUTE_NAME)),
                        PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                        PropertyFactory.textSize(11.5f),
                        PropertyFactory.textOffset(arrayOf(0f, 1.50f)),
                        PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                        PropertyFactory.textColor(if (isDarkTheme) "#D79A86" else "#8D4028"),
                        PropertyFactory.textHaloColor(labelHaloColor),
                        PropertyFactory.textHaloWidth(1.6f),
                        PropertyFactory.textAllowOverlap(true),
                        PropertyFactory.textIgnorePlacement(true),
                    )
                    .withFilter(
                        Expression.eq(
                            Expression.get(GeoJsonSerializer.PROP_TIER),
                            Expression.literal(GeoJsonSerializer.TIER_SAME_LINE_OPPOSITE),
                        ),
                    )
            style.addLayer(oppSameLineLabel)
        }

        if (style.getLayer(LAYER_SAMELINE_BUSES_ICON) == null) {
            val sameLineIcon = SymbolLayer(LAYER_SAMELINE_BUSES_ICON, SOURCE_BUSES_HIGHLIGHTED)
                .withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_BUS_SAME_LINE),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(10, 0.52f),
                            Expression.stop(13, 0.72f),
                            Expression.stop(15, 0.90f),
                            Expression.stop(17, 1.08f),
                        ),
                    ),
                    PropertyFactory.iconRotate(Expression.get(GeoJsonSerializer.PROP_AZIMUTH)),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
                .withFilter(
                    Expression.eq(
                        Expression.get(GeoJsonSerializer.PROP_TIER),
                        Expression.literal(GeoJsonSerializer.TIER_SAME_LINE),
                    ),
                )
            style.addLayer(sameLineIcon)
        }

        if (style.getLayer(LAYER_SAMELINE_BUSES_LABEL) == null) {
            val sameLineLabel = SymbolLayer(LAYER_SAMELINE_BUSES_LABEL, SOURCE_BUSES_HIGHLIGHTED)
                .withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_ROUTE_NAME)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textSize(12.5f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.55f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(if (isDarkTheme) "#FF8A65" else "#C62800"),
                    PropertyFactory.textHaloColor(labelHaloColor),
                    PropertyFactory.textHaloWidth(1.8f),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                )
                .withFilter(
                    Expression.eq(
                        Expression.get(GeoJsonSerializer.PROP_TIER),
                        Expression.literal(GeoJsonSerializer.TIER_SAME_LINE),
                    ),
                )
            style.addLayer(sameLineLabel)
        }

        if (style.getLayer(LAYER_PINNED_BUSES_ICON) == null) {
            val pinnedIcon = SymbolLayer(LAYER_PINNED_BUSES_ICON, SOURCE_BUSES_HIGHLIGHTED)
                .withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_BUS_PINNED),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(10, 0.56f),
                            Expression.stop(13, 0.76f),
                            Expression.stop(15, 0.95f),
                            Expression.stop(17, 1.12f),
                        ),
                    ),
                    PropertyFactory.iconRotate(Expression.get(GeoJsonSerializer.PROP_AZIMUTH)),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
                .withFilter(
                    Expression.eq(
                        Expression.get(GeoJsonSerializer.PROP_TIER),
                        Expression.literal(GeoJsonSerializer.TIER_PINNED),
                    ),
                )
            style.addLayer(pinnedIcon)
        }

        if (style.getLayer(LAYER_PINNED_BUSES_LABEL) == null) {
            val pinnedLabel = SymbolLayer(LAYER_PINNED_BUSES_LABEL, SOURCE_BUSES_HIGHLIGHTED)
                .withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_ROUTE_NAME)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textSize(13f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.6f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(if (isDarkTheme) "#B388FF" else "#5E35B1"),
                    PropertyFactory.textHaloColor(labelHaloColor),
                    PropertyFactory.textHaloWidth(2.0f),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                )
                .withFilter(
                    Expression.eq(
                        Expression.get(GeoJsonSerializer.PROP_TIER),
                        Expression.literal(GeoJsonSerializer.TIER_PINNED),
                    ),
                )
            style.addLayer(pinnedLabel)
        }

        if (style.getLayer(LAYER_SELECTED_BUS_ICON) == null) {
            val selectedIcon = SymbolLayer(LAYER_SELECTED_BUS_ICON, SOURCE_BUSES_HIGHLIGHTED)
                .withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_BUS_SELECTED),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(10, 0.62f),
                            Expression.stop(13, 0.82f),
                            Expression.stop(15, 1.02f),
                            Expression.stop(17, 1.20f),
                        ),
                    ),
                    PropertyFactory.iconRotate(Expression.get(GeoJsonSerializer.PROP_AZIMUTH)),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
                .withFilter(
                    Expression.eq(
                        Expression.get(GeoJsonSerializer.PROP_TIER),
                        Expression.literal(GeoJsonSerializer.TIER_SELECTED),
                    ),
                )
            style.addLayer(selectedIcon)
        }

        if (style.getLayer(LAYER_SELECTED_BUS_LABEL) == null) {
            val selectedLabel = SymbolLayer(LAYER_SELECTED_BUS_LABEL, SOURCE_BUSES_HIGHLIGHTED)
                .withProperties(
                    PropertyFactory.visibility(Property.VISIBLE),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_ROUTE_NAME)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textSize(14f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.65f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(if (isDarkTheme) "#FFAB91" else "#B71C1C"),
                    PropertyFactory.textHaloColor(labelHaloColor),
                    PropertyFactory.textHaloWidth(2.2f),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                )
                .withFilter(
                    Expression.eq(
                        Expression.get(GeoJsonSerializer.PROP_TIER),
                        Expression.literal(GeoJsonSerializer.TIER_SELECTED),
                    ),
                )
            style.addLayer(selectedLabel)
        }
    }

    private fun setupMetroLayers(
        style: Style,
        isDarkTheme: Boolean,
        metroVis: String,
        labelHaloColor: String,
    ) {
        // 0a. Zoomed-in Metro station concourse & underground exit corridor structures (zoom >= 14.8)
        if (style.getLayer(LAYER_METRO_STRUCTURE_FILL) == null) {
            val structureFill = FillLayer(LAYER_METRO_STRUCTURE_FILL, SOURCE_METRO_STRUCTURES)
                .withProperties(
                    PropertyFactory.visibility(metroVis),
                    PropertyFactory.fillColor(Expression.get("color")),
                    PropertyFactory.fillOpacity(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(14.8f, 0.08f),
                            Expression.stop(16.2f, if (isDarkTheme) 0.26f else 0.20f),
                            Expression.stop(18.0f, if (isDarkTheme) 0.34f else 0.26f),
                        ),
                    ),
                )
            structureFill.minZoom = 14.8f
            style.addLayer(structureFill)
        }

        if (style.getLayer(LAYER_METRO_STRUCTURE_OUTLINE) == null) {
            val structureOutline = LineLayer(LAYER_METRO_STRUCTURE_OUTLINE, SOURCE_METRO_STRUCTURES)
                .withProperties(
                    PropertyFactory.visibility(metroVis),
                    PropertyFactory.lineColor(Expression.get("color")),
                    PropertyFactory.lineWidth(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(14.8f, 1.1f),
                            Expression.stop(17.0f, 2.2f),
                        ),
                    ),
                    PropertyFactory.lineDasharray(arrayOf(2.2f, 1.4f)),
                    PropertyFactory.lineOpacity(if (isDarkTheme) 0.78f else 0.72f),
                )
            structureOutline.minZoom = 14.8f
            style.addLayer(structureOutline)
        }

        // Vector-tile indoor underground station walkways from openmaptiles (when present at zoom >= 15.2)
        val hasOpenMapTilesSource =
            runCatching { style.getSource("openmaptiles") }.getOrNull() != null
        if (hasOpenMapTilesSource && style.getLayer(LAYER_METRO_VT_INDOOR_WALKWAYS) == null) {
            val indoorWalkways = LineLayer(LAYER_METRO_VT_INDOOR_WALKWAYS, "openmaptiles")
                .withProperties(
                    PropertyFactory.visibility(metroVis),
                    PropertyFactory.lineColor(if (isDarkTheme) "#90A4AE" else "#546E7A"),
                    PropertyFactory.lineWidth(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(15.2f, 1.4f),
                            Expression.stop(17.5f, 3.2f),
                        ),
                    ),
                    PropertyFactory.lineDasharray(arrayOf(1.5f, 1.5f)),
                    PropertyFactory.lineOpacity(0.58f),
                )
            indoorWalkways.sourceLayer = "transportation"
            indoorWalkways.setFilter(
                Expression.eq(
                    Expression.get("indoor"),
                    Expression.literal(1),
                ),
            )
            indoorWalkways.minZoom = 15.2f
            style.addLayer(indoorWalkways)
        }

        // 0b. Colored Taipei Metro lines visible across ALL zoom levels (minZoom = 0)
        if (style.getLayer(LAYER_METRO_LINES_CASING) == null) {
            val metroCasing = LineLayer(LAYER_METRO_LINES_CASING, SOURCE_METRO_LINES)
                .withProperties(
                    PropertyFactory.visibility(metroVis),
                    PropertyFactory.lineColor(if (isDarkTheme) "#0B111A" else "#FFFFFF"),
                    PropertyFactory.lineWidth(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(7, 2.2f),
                            Expression.stop(11, 4.2f),
                            Expression.stop(14, 5.8f),
                            Expression.stop(17, 8.2f),
                        ),
                    ),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    PropertyFactory.lineOpacity(0.84f),
                )
            metroCasing.minZoom = 0f
            style.addLayer(metroCasing)
        }

        if (style.getLayer(LAYER_METRO_LINES) == null) {
            val metroLines = LineLayer(LAYER_METRO_LINES, SOURCE_METRO_LINES)
                .withProperties(
                    PropertyFactory.visibility(metroVis),
                    PropertyFactory.lineColor(Expression.get("color")),
                    PropertyFactory.lineWidth(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(7, 1.4f),
                            Expression.stop(10, 2.2f),
                            Expression.stop(12, 3.0f),
                            Expression.stop(14, 4.2f),
                            Expression.stop(17, 6.2f),
                        ),
                    ),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    PropertyFactory.lineOpacity(0.92f),
                )
            metroLines.minZoom = 0f
            style.addLayer(metroLines)
        }

        // 0c. Metro station icons & station labels
        if (style.getLayer(LAYER_METRO_STATIONS_ICON) == null) {
            val metroStationsIcon = SymbolLayer(LAYER_METRO_STATIONS_ICON, SOURCE_METRO_STATIONS)
                .withProperties(
                    PropertyFactory.visibility(metroVis),
                    PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_METRO_STATION),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(11.0f, 0.65f),
                            Expression.stop(14.0f, 0.90f),
                            Expression.stop(16.5f, 1.08f),
                        ),
                    ),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
            metroStationsIcon.minZoom = 11.0f
            style.addLayer(metroStationsIcon)
        }

        if (style.getLayer(LAYER_METRO_STATIONS_LABEL) == null) {
            val metroStationsLabel = SymbolLayer(LAYER_METRO_STATIONS_LABEL, SOURCE_METRO_STATIONS)
                .withProperties(
                    PropertyFactory.visibility(metroVis),
                    PropertyFactory.textField(Expression.get("name")),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(12.5f, 10.8f),
                            Expression.stop(15.5f, 12.6f),
                        ),
                    ),
                    PropertyFactory.textOffset(arrayOf(0f, 1.05f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(if (isDarkTheme) "#90CAF9" else "#005A9C"),
                    PropertyFactory.textHaloColor(labelHaloColor),
                    PropertyFactory.textHaloWidth(1.8f),
                    PropertyFactory.textOptional(true),
                )
            metroStationsLabel.minZoom = 12.5f
            style.addLayer(metroStationsLabel)
        }

        // 0d. Numbered Taipei Metro exit badges when zoomed in (zoom >= 15.0)
        if (style.getLayer(LAYER_METRO_EXITS) == null) {
            val metroExits = SymbolLayer(LAYER_METRO_EXITS, SOURCE_METRO_EXITS)
                .withProperties(
                    PropertyFactory.visibility(metroVis),
                    PropertyFactory.iconImage(
                        Expression.concat(
                            Expression.literal(BusMarkerBitmaps.IMAGE_METRO_EXIT_PREFIX),
                            Expression.get("badge"),
                        ),
                    ),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(15.0f, 0.78f),
                            Expression.stop(16.5f, 0.96f),
                            Expression.stop(18.0f, 1.10f),
                        ),
                    ),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                )
            metroExits.minZoom = 15.0f
            style.addLayer(metroExits)
        }
    }
}
