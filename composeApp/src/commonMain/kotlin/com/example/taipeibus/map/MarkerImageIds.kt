package com.example.taipeibus.map

object MarkerImageIds {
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

    fun metroExitImageId(badge: String): String = "$IMAGE_METRO_EXIT_PREFIX$badge"

    fun stopClusterImageId(code: String, selected: Boolean): String {
        return "taipei-stop-cluster-$code-${if (selected) 1 else 0}"
    }
}
