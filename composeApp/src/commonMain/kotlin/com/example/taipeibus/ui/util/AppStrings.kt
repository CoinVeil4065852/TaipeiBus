package com.example.taipeibus.ui.util

import com.example.taipeibus.data.StopEtaInfo

object AppStrings {
    const val LOADING_SHORT = "載入中…"
    const val ERROR_NETWORK_GENERIC = "網路錯誤"
    const val TILES_UPDATE_CONNECTING = "正在連線 OpenFreeMap 圖磚伺服器…"
    const val TILES_UPDATE_COMPLETED = "全臺離線地圖下載完成！已切換至離線地圖。"
    const val TILES_UPDATE_CANCELLED = "已取消下載離線地圖。"
    const val TILES_DELETED_TO_STREAMING = "已刪除離線地圖，已切換回線上串流模式。"
    const val TILES_CACHE_CLEARED = "已清除線上串流地圖快取。"

    fun errorOfflineMapLoadFailed(reason: String?): String =
        "地圖載入失敗: ${reason ?: ERROR_NETWORK_GENERIC}"

    fun errorBusUpdateFailed(reason: String): String =
        "公車資料更新失敗: $reason"

    fun statusLastUpdatedBuses(timeText: String, totalActiveBuses: Int): String =
        "$timeText · $totalActiveBuses 輛營運中"

    fun tilesUpdateFailed(reason: String?): String =
        "下載失敗：${reason ?: ERROR_NETWORK_GENERIC}"
}

fun StopEtaInfo.shortMapLabel(): String {
    return when {
        estimateSeconds in 0..45 -> "進站中"
        estimateSeconds in 46..119 -> "1分"
        estimateSeconds >= 120 -> "${estimateSeconds / 60}分"
        estimateSeconds == -1 -> "未發車"
        estimateSeconds == -3 -> "末班過"
        else -> ""
    }
}
