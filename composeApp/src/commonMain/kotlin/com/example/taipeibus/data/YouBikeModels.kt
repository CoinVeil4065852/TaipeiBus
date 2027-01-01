package com.example.taipeibus.data

import com.example.taipeibus.shared.TaiwanYouBikeAreas
import org.jetbrains.compose.resources.StringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.youbike_tier_low_bikes
import taipeibus.composeapp.generated.resources.youbike_tier_low_spaces
import taipeibus.composeapp.generated.resources.youbike_tier_no_ordinary_bikes
import taipeibus.composeapp.generated.resources.youbike_tier_no_spaces
import taipeibus.composeapp.generated.resources.youbike_tier_plenty
import taipeibus.composeapp.generated.resources.youbike_tier_unavailable

enum class YouBikeColorTier(
    val tierIndex: Int,
    val labelRes: StringResource,
    val badgeArgb: Int,
    val darkTextArgb: Int,
) {
    PLENTY(
        tierIndex = 0,
        labelRes = Res.string.youbike_tier_plenty,
        badgeArgb = 0xFF2E7D32.toInt(),
        darkTextArgb = 0xFF81C784.toInt(),
    ),
    LOW_BIKES(
        tierIndex = 1,
        labelRes = Res.string.youbike_tier_low_bikes,
        badgeArgb = 0xFFEF6C00.toInt(),
        darkTextArgb = 0xFFFFB74D.toInt(),
    ),
    LOW_SPACES(
        tierIndex = 2,
        labelRes = Res.string.youbike_tier_low_spaces,
        badgeArgb = 0xFF00838F.toInt(),
        darkTextArgb = 0xFF4DD0E1.toInt(),
    ),
    NO_SPACES(
        tierIndex = 3,
        labelRes = Res.string.youbike_tier_no_spaces,
        badgeArgb = 0xFF3949AB.toInt(),
        darkTextArgb = 0xFF9FA8DA.toInt(),
    ),
    NO_ORDINARY_BIKES(
        tierIndex = 4,
        labelRes = Res.string.youbike_tier_no_ordinary_bikes,
        badgeArgb = 0xFFC62828.toInt(),
        darkTextArgb = 0xFFFF8A80.toInt(),
    ),
    UNAVAILABLE(
        tierIndex = 5,
        labelRes = Res.string.youbike_tier_unavailable,
        badgeArgb = 0xFF546E7A.toInt(),
        darkTextArgb = 0xFFB0BEC5.toInt(),
    ),
    ;

    fun contentTextArgb(isDarkTheme: Boolean): Int {
        return if (isDarkTheme) darkTextArgb else badgeArgb
    }

    companion object {
        fun resolve(
            status: Int,
            ordinaryBikes: Int,
            emptySpaces: Int,
        ): YouBikeColorTier {
            return when {
                status != 1 || (ordinaryBikes <= 0 && emptySpaces <= 0) -> UNAVAILABLE
                ordinaryBikes <= 0 -> NO_ORDINARY_BIKES
                emptySpaces <= 0 -> NO_SPACES
                ordinaryBikes <= 3 -> LOW_BIKES
                emptySpaces <= 3 -> LOW_SPACES
                else -> PLENTY
            }
        }
    }
}

data class YouBikeStation(
    val stationNo: String,
    val areaCode: String,
    val nameTw: String,
    val districtTw: String,
    val addressTw: String,
    val status: Int,
    val totalSpaces: Int,
    val availableBikes: Int,
    val ordinaryBikes: Int,
    val electricBikes: Int,
    val emptySpaces: Int,
    val forbiddenSpaces: Int,
    val latitude: Double,
    val longitude: Double,
    val updatedAt: String,
) {
    val isActive: Boolean
        get() = status == 1

    val colorTier: YouBikeColorTier
        get() = YouBikeColorTier.resolve(
            status = status,
            ordinaryBikes = ordinaryBikes,
            emptySpaces = emptySpaces,
        )

    val spaceRingTierIndex: Int
        get() = when {
            !isActive -> 0
            emptySpaces <= 0 -> 1
            emptySpaces <= 3 -> 2
            else -> 3
        }

    val electricPillTierIndex: Int
        get() {
            val elc = if (isActive) electricBikes.coerceIn(0, 99) else 0
            return when {
                elc <= 0 -> 0
                elc < 10 -> 1
                else -> 2
            }
        }

    fun markerImageId(
        selected: Boolean = false,
        isDarkTheme: Boolean = false,
    ): String {
        val themeChar = if (isDarkTheme) 'd' else 'l'
        val selFlag = if (selected) 1 else 0
        if (!isActive) {
            return "yb_${themeChar}_off_${colorTier.tierIndex}_$selFlag"
        }
        val ord = ordinaryBikes.coerceIn(0, 99)
        val spc = emptySpaces.coerceIn(0, 99)
        val elc = electricBikes.coerceIn(0, 99)
        return "yb_${themeChar}_${colorTier.tierIndex}_${ord}_${spc}_${elc}_$selFlag"
    }

    fun templateImageId(
        selected: Boolean = false,
        isDarkTheme: Boolean = false,
    ): String {
        return formatTemplateImageId(
            isDarkTheme = isDarkTheme,
            colorTierIndex = colorTier.tierIndex,
            spaceRingTierIndex = spaceRingTierIndex,
            electricPillTierIndex = electricPillTierIndex,
            selected = selected,
        )
    }

    companion object {
        const val AREA_CODE_TAIPEI = "00"
        const val AREA_CODE_NEW_TAIPEI = "05"

        val VALID_TEMPLATE_TIER_PAIRS: List<Pair<YouBikeColorTier, Int>> = listOf(
            YouBikeColorTier.PLENTY to 3,
            YouBikeColorTier.LOW_BIKES to 2,
            YouBikeColorTier.LOW_BIKES to 3,
            YouBikeColorTier.LOW_SPACES to 2,
            YouBikeColorTier.NO_SPACES to 1,
            YouBikeColorTier.NO_ORDINARY_BIKES to 2,
            YouBikeColorTier.NO_ORDINARY_BIKES to 3,
            YouBikeColorTier.UNAVAILABLE to 0,
            YouBikeColorTier.UNAVAILABLE to 1,
        )

        fun formatTemplateImageId(
            isDarkTheme: Boolean,
            colorTierIndex: Int,
            spaceRingTierIndex: Int,
            electricPillTierIndex: Int,
            selected: Boolean,
        ): String {
            val themeChar = if (isDarkTheme) 'd' else 'l'
            val selFlag = if (selected) 1 else 0
            return "ybt_${themeChar}_${colorTierIndex}_${spaceRingTierIndex}_${electricPillTierIndex}_$selFlag"
        }

        fun isTaipeiOrNewTaipei(areaCode: String?): Boolean {
            return areaCode == AREA_CODE_TAIPEI || areaCode == AREA_CODE_NEW_TAIPEI
        }

        fun isSupportedArea(areaCode: String?): Boolean {
            return areaCode != null && TaiwanYouBikeAreas.encodeAreaCode(areaCode) != null
        }
    }
}
