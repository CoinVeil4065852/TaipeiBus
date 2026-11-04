package com.example.taipeibus.map

import android.content.Context
import com.example.taipeibus.map.BusMarkerBitmaps.BusVisualVariant
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource

object MapStyleLayerManager {

    const val SOURCE_BUSES = "taipei-buses-source"
    const val SOURCE_BUSES_HIGHLIGHTED = "taipei-buses-highlighted-source"
    const val SOURCE_ROUTE_LINE = "taipei-selected-route-line-source"
    const val SOURCE_ROUTE_STOPS = "taipei-selected-route-stops-source"
    const val SOURCE_YOUBIKE = "taipei-youbike-source"

    const val LAYER_BUILDING_3D = "building-3d"

    // Background layer: other buses
    const val LAYER_OTHER_BUSES_ICON = "taipei-other-buses-icon-layer"
    const val LAYER_OTHER_BUSES_LABEL = "taipei-other-buses-label-layer"

    // YouBike layers (visible when zoomed in >= 13.8, overlap allowed)
    const val LAYER_YOUBIKE_STATIONS = "taipei-youbike-stations-layer"
    const val LAYER_YOUBIKE_SELECTED = "taipei-youbike-selected-layer"

    // Foreground layers: selected route line & stations (appear IN FRONT of other buses)
    const val LAYER_ROUTE_CASING = "taipei-route-line-casing-layer"
    const val LAYER_ROUTE_LINE = "taipei-route-line-layer"
    const val LAYER_ROUTE_STOPS = "taipei-route-stops-layer"
    const val LAYER_ROUTE_STOP_SELECTED = "taipei-route-stop-selected-layer"

    // Topmost layers: same-line buses, pinned buses, and selected bus
    const val LAYER_SAMELINE_BUSES_ICON = "taipei-sameline-buses-icon-layer"
    const val LAYER_SAMELINE_BUSES_LABEL = "taipei-sameline-buses-label-layer"
    const val LAYER_PINNED_BUSES_ICON = "taipei-pinned-buses-icon-layer"
    const val LAYER_PINNED_BUSES_LABEL = "taipei-pinned-buses-label-layer"
    const val LAYER_SELECTED_BUS_ICON = "taipei-selected-bus-icon-layer"
    const val LAYER_SELECTED_BUS_LABEL = "taipei-selected-bus-label-layer"

    val ALL_BUS_ICON_AND_LABEL_LAYERS = arrayOf(
        LAYER_OTHER_BUSES_ICON,
        LAYER_OTHER_BUSES_LABEL,
        LAYER_SAMELINE_BUSES_ICON,
        LAYER_SAMELINE_BUSES_LABEL,
        LAYER_PINNED_BUSES_ICON,
        LAYER_PINNED_BUSES_LABEL,
        LAYER_SELECTED_BUS_ICON,
        LAYER_SELECTED_BUS_LABEL,
    )

    val ALL_BUS_CLICK_LAYERS = arrayOf(
        LAYER_SELECTED_BUS_ICON,
        LAYER_SELECTED_BUS_LABEL,
        LAYER_PINNED_BUSES_ICON,
        LAYER_PINNED_BUSES_LABEL,
        LAYER_SAMELINE_BUSES_ICON,
        LAYER_SAMELINE_BUSES_LABEL,
        LAYER_OTHER_BUSES_ICON,
        LAYER_OTHER_BUSES_LABEL,
    )

    fun updateBusLayersVisibility(style: Style, isBusEnabled: Boolean) {
        val vis = if (isBusEnabled) Property.VISIBLE else Property.NONE
        ALL_BUS_ICON_AND_LABEL_LAYERS.forEach { layerId ->
            style.getLayer(layerId)?.setProperties(PropertyFactory.visibility(vis))
        }
        style.getLayer(LAYER_ROUTE_CASING)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_ROUTE_LINE)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_ROUTE_STOPS)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_ROUTE_STOP_SELECTED)?.setProperties(PropertyFactory.visibility(vis))
    }

    fun updateYouBikeLayersVisibility(style: Style, isYouBikeEnabled: Boolean) {
        val vis = if (isYouBikeEnabled) Property.VISIBLE else Property.NONE
        style.getLayer(LAYER_YOUBIKE_STATIONS)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_YOUBIKE_SELECTED)?.setProperties(PropertyFactory.visibility(vis))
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
     * 1. `other-buses` (tier 0) render at the bottom of the transit stack.
     * 2. `youbike-stations` and `youbike-selected` render compact text-free icons (with overlap allowed).
     * 3. `selected-route-line` and `selected-route-stops` render IN FRONT of `other-buses`.
     * 4. `sameline-buses` (tier 1), `pinned-buses` (tier 2), and `selected-bus` (tier 3)
     *    render at the very front.
     */
    fun setupTransitSourcesAndLayers(
        context: Context,
        style: Style,
        isDarkTheme: Boolean,
        isBusEnabled: Boolean,
        isYouBikeEnabled: Boolean,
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

        val busSourceOptions = GeoJsonOptions().withCluster(false).withMaxZoom(15)
        val stationSourceOptions = GeoJsonOptions().withCluster(false).withMaxZoom(14)

        if (style.getSource(SOURCE_BUSES) == null) {
            style.addSource(GeoJsonSource(SOURCE_BUSES, busSourceOptions))
        }
        if (style.getSource(SOURCE_BUSES_HIGHLIGHTED) == null) {
            style.addSource(GeoJsonSource(SOURCE_BUSES_HIGHLIGHTED, busSourceOptions))
        }
        if (style.getSource(SOURCE_ROUTE_LINE) == null) {
            style.addSource(GeoJsonSource(SOURCE_ROUTE_LINE))
        }
        if (style.getSource(SOURCE_ROUTE_STOPS) == null) {
            style.addSource(GeoJsonSource(SOURCE_ROUTE_STOPS, stationSourceOptions))
        }
        if (style.getSource(SOURCE_YOUBIKE) == null) {
            style.addSource(GeoJsonSource(SOURCE_YOUBIKE, stationSourceOptions))
        }

        val labelHaloColor = if (isDarkTheme) "#111722" else "#FFFFFF"
        val otherBusLabelColor = if (isDarkTheme) "#90CAF9" else "#0A3D7A"
        val stopLabelColor = if (isDarkTheme) "#F1F5F9" else "#1E293B"
        val busVis = if (isBusEnabled) Property.VISIBLE else Property.NONE
        val youBikeVis = if (isYouBikeEnabled) Property.VISIBLE else Property.NONE

        // 1. Background: Buses of OTHER lines (tier == 0)
        if (style.getLayer(LAYER_OTHER_BUSES_ICON) == null) {
            val otherIconLayer = SymbolLayer(LAYER_OTHER_BUSES_ICON, SOURCE_BUSES).withProperties(
                PropertyFactory.visibility(busVis),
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
                PropertyFactory.visibility(busVis),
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

        // 2. YouBike 2.0 / 2.0E Stations Layer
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
                )
                .withFilter(
                    Expression.eq(
                        Expression.get(GeoJsonSerializer.PROP_YB_SELECTED),
                        Expression.literal(0),
                    ),
                )
            youBikeLayer.minZoom = 13.8f
            style.addLayer(youBikeLayer)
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
                )
                .withFilter(
                    Expression.eq(
                        Expression.get(GeoJsonSerializer.PROP_YB_SELECTED),
                        Expression.literal(1),
                    ),
                )
            youBikeSelectedLayer.minZoom = 13.5f
            style.addLayer(youBikeSelectedLayer)
        }

        // 3. Middle Foreground: Selected Bus Line & Stations
        if (style.getLayer(LAYER_ROUTE_CASING) == null) {
            val casingLayer = LineLayer(LAYER_ROUTE_CASING, SOURCE_ROUTE_LINE).withProperties(
                PropertyFactory.visibility(busVis),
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
                PropertyFactory.visibility(busVis),
                PropertyFactory.lineColor("#FF5722"),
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
                PropertyFactory.lineOpacity(0.96f),
            )
            style.addLayer(routeLayer)
        }

        if (style.getLayer(LAYER_ROUTE_STOPS) == null) {
            val stopsLayer = SymbolLayer(LAYER_ROUTE_STOPS, SOURCE_ROUTE_STOPS)
                .withProperties(
                    PropertyFactory.visibility(busVis),
                    PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_STATION),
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
            style.addLayer(stopsLayer)
        }

        if (style.getLayer(LAYER_ROUTE_STOP_SELECTED) == null) {
            val selectedStopLayer = SymbolLayer(LAYER_ROUTE_STOP_SELECTED, SOURCE_ROUTE_STOPS)
                .withProperties(
                    PropertyFactory.visibility(busVis),
                    PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_STATION_SELECTED),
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

        // 4. Topmost Foreground: Same-line, Pinned, and Selected buses
        addHighlightedBusTierLayers(
            style = style,
            busVis = busVis,
            isDarkTheme = isDarkTheme,
            labelHaloColor = labelHaloColor,
        )
    }

    private fun addHighlightedBusTierLayers(
        style: Style,
        busVis: String,
        isDarkTheme: Boolean,
        labelHaloColor: String,
    ) {
        if (style.getLayer(LAYER_SAMELINE_BUSES_ICON) == null) {
            val sameLineIcon = SymbolLayer(LAYER_SAMELINE_BUSES_ICON, SOURCE_BUSES_HIGHLIGHTED)
                .withProperties(
                    PropertyFactory.visibility(busVis),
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
                    PropertyFactory.visibility(busVis),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_ROUTE_NAME)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textSize(12.5f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.55f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(if (isDarkTheme) "#FFB74D" else "#E65100"),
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
                    PropertyFactory.visibility(busVis),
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
                    PropertyFactory.visibility(busVis),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_ROUTE_NAME)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textSize(13f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.6f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(if (isDarkTheme) "#EA80FC" else "#6A1B9A"),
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
                    PropertyFactory.visibility(busVis),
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
                    PropertyFactory.visibility(busVis),
                    PropertyFactory.textField(Expression.get(GeoJsonSerializer.PROP_ROUTE_NAME)),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textSize(14f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.65f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(if (isDarkTheme) "#FF8A65" else "#BF360C"),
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
}
