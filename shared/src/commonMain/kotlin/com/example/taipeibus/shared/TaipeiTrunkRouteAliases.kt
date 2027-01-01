package com.example.taipeibus.shared

data class TrunkRouteAliasInfo(
    val displayOldNumber: String,
    val primaryAliases: List<String>,
    val secondaryAliases: List<String> = emptyList(),
    val showBadge: Boolean = true,
)

object TaipeiTrunkRouteAliases {

    private val byNormalizedName: Map<String, TrunkRouteAliasInfo> = mapOf(
        "仁愛幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "263",
            primaryAliases = listOf("263"),
        ),
        "民生幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "518",
            primaryAliases = listOf("518"),
        ),
        "松江新生幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "642",
            primaryAliases = listOf("642"),
        ),
        "敦化幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "285",
            primaryAliases = listOf("285"),
        ),
        "內湖幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "287",
            primaryAliases = listOf("287"),
        ),
        "忠孝幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "232副",
            primaryAliases = listOf("232副", "232副線"),
            secondaryAliases = listOf("232"),
        ),
        "信義幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "588",
            primaryAliases = listOf("588", "信義新幹線"),
        ),
        "和平幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "15",
            primaryAliases = listOf("15"),
        ),
        "南京幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "棕9",
            primaryAliases = listOf("棕9", "br9", "棕9路"),
        ),
        "民權幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "紅32",
            primaryAliases = listOf("紅32", "r32", "紅32路"),
        ),
        "中山幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "220",
            primaryAliases = listOf("220"),
        ),
        "羅斯福路幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "236",
            primaryAliases = listOf("236", "236區"),
        ),
        "基隆路幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "650",
            primaryAliases = listOf("650"),
        ),
        "重慶幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "601",
            primaryAliases = listOf("601"),
        ),
        "復興幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "74",
            primaryAliases = listOf("74"),
        ),
        "承德幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "266",
            primaryAliases = listOf("266", "266區"),
        ),
        "北環幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "620",
            primaryAliases = listOf("620"),
        ),
        "南環幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "綠1",
            primaryAliases = listOf("綠1", "g1", "綠1路"),
        ),
        "東環幹線" to TrunkRouteAliasInfo(
            displayOldNumber = "綠16",
            primaryAliases = listOf("綠16", "g16", "綠16路"),
        ),
        "982" to TrunkRouteAliasInfo(
            displayOldNumber = "環狀線先導",
            primaryAliases = listOf("環狀線先導", "環狀線先導公車"),
            showBadge = false,
        ),
    )

    fun infoFor(normalizedRouteName: String): TrunkRouteAliasInfo? {
        return byNormalizedName[normalizedRouteName]
    }

    fun displayFormerRouteLabel(normalizedRouteName: String): String? {
        val info = byNormalizedName[normalizedRouteName] ?: return null
        return info.displayOldNumber.takeIf { info.showBadge }
    }

    fun bestAliasMatchScore(normalizedRouteName: String, normQuery: String): Int {
        if (normQuery.isEmpty()) return 0
        val info = byNormalizedName[normalizedRouteName] ?: return 0

        for (alias in info.primaryAliases) {
            if (alias == normQuery) return 960
        }
        for (alias in info.secondaryAliases) {
            if (alias == normQuery) return 920
        }
        if (normQuery.length >= 2) {
            for (alias in info.primaryAliases) {
                if (alias.startsWith(normQuery)) return 780
            }
            for (alias in info.secondaryAliases) {
                if (alias.startsWith(normQuery)) return 780
            }
            for (alias in info.primaryAliases) {
                if (alias.contains(normQuery)) return 600
            }
            for (alias in info.secondaryAliases) {
                if (alias.contains(normQuery)) return 600
            }
        }
        return 0
    }

    fun matchesExactRouteOrAlias(normalizedRouteName: String, normQuery: String): Boolean {
        if (normQuery.isEmpty()) return false
        if (normalizedRouteName == normQuery) return true
        val info = byNormalizedName[normalizedRouteName] ?: return false
        return info.primaryAliases.contains(normQuery) || info.secondaryAliases.contains(normQuery)
    }
}
