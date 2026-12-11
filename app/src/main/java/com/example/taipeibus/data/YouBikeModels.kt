package com.example.taipeibus.data

import androidx.annotation.StringRes
import com.example.taipeibus.R

/**
 * Availability color tier determined by ordinary bikes (`yb2`) and available return spaces (`empty_spaces`).
 */
enum class YouBikeColorTier(
    val tierIndex: Int,
    @param:StringRes @field:StringRes val labelRes: Int,
    val badgeArgb: Int,
    val darkTextArgb: Int,
) {
    /** Plenty of ordinary bikes (>= 4) and available return spaces (>= 4). */
    PLENTY(
        tierIndex = 0,
        labelRes = R.string.youbike_tier_plenty,
        badgeArgb = 0xFF2E7D32.toInt(),
        darkTextArgb = 0xFF81C784.toInt(),
    ),

    /** Low ordinary bikes (1..3), with available spaces (>= 1). */
    LOW_BIKES(
        tierIndex = 1,
        labelRes = R.string.youbike_tier_low_bikes,
        badgeArgb = 0xFFEF6C00.toInt(),
        darkTextArgb = 0xFFFFB74D.toInt(),
    ),

    /** Plenty of ordinary bikes (>= 4), but low available spaces (1..3). */
    LOW_SPACES(
        tierIndex = 2,
        labelRes = R.string.youbike_tier_low_spaces,
        badgeArgb = 0xFF00838F.toInt(),
        darkTextArgb = 0xFF4DD0E1.toInt(),
    ),

    /** Ordinary bikes available (> 0), but 0 empty spaces to return. */
    NO_SPACES(
        tierIndex = 3,
        labelRes = R.string.youbike_tier_no_spaces,
        badgeArgb = 0xFF3949AB.toInt(),
        darkTextArgb = 0xFF9FA8DA.toInt(),
    ),

    /** 0 ordinary bikes available to rent, with return spaces (> 0). */
    NO_ORDINARY_BIKES(
        tierIndex = 4,
        labelRes = R.string.youbike_tier_no_ordinary_bikes,
        badgeArgb = 0xFFC62828.toInt(),
        darkTextArgb = 0xFFFF8A80.toInt(),
    ),

    /** Station suspended or 0 ordinary bikes and 0 available spaces. */
    UNAVAILABLE(
        tierIndex = 5,
        labelRes = R.string.youbike_tier_unavailable,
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

    /**
     * Ring color tier for the bottom-right return-spaces circle:
     * 0 = inactive station, 1 = 0 empty spaces, 2 = 1..3 empty spaces, 3 = >= 4 empty spaces.
     */
    val spaceRingTierIndex: Int
        get() = when {
            !isActive -> 0
            emptySpaces <= 0 -> 1
            emptySpaces <= 3 -> 2
            else -> 3
        }

    /**
     * Top electric pill visual tier:
     * 0 = 0 electric bikes (gray narrow pill),
     * 1 = 1..9 electric bikes (amber narrow pill),
     * 2 = >= 10 electric bikes (amber wide pill).
     */
    val electricPillTierIndex: Int
        get() {
            val elc = if (isActive) electricBikes.coerceIn(0, 99) else 0
            return when {
                elc <= 0 -> 0
                elc < 10 -> 1
                else -> 2
            }
        }

    /**
     * Compact sprite key encoding theme, availability color tier, ordinary bikes count,
     * available spaces count, electric bikes count, and selection state.
     */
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

    /**
     * Static badge-template sprite key (without dynamic bike/space/electric counts).
     * Only 50 finite templates exist per theme, so all are pre-registered once on style load
     * while dynamic counts are rendered via MapLibre native SDF symbol text layers.
     */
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

        /**
         * Exhaustive list of reachable `(colorTier, spaceRingTierIndex)` pairs for template
         * pre-registration. Combined with `electricPillTierIndex` (0..2, or 0 when inactive)
         * and `selected` (false/true), this yields exactly 50 static sprites per theme.
         */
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
    }
}
