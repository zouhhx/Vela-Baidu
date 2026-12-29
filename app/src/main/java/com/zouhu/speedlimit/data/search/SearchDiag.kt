package com.zouhu.speedlimit.data.search

/**
 * Pure redacted diagnostic formatters for `[SEARCH]` traces in `NavTrace`.
 *
 * Records only query text, resolved city name, SDK error codes, raw/kept/dropped counts,
 * timeout flags, and short public POI names — never coordinates, addresses, or credentials.
 */
internal object SearchDiag {
    private const val MAX_NAMES = 6
    private const val MAX_NAME_CHARS = 24

    fun cityLabel(inCity: String): String =
        inCity.trim().ifEmpty { "(empty->全国)" }

    fun formatNames(
        names: List<String>,
        maxItems: Int = MAX_NAMES,
        maxItemChars: Int = MAX_NAME_CHARS,
    ): String {
        if (names.isEmpty()) return "[]"
        val cleaned = names
            .asSequence()
            .map { sanitizeToken(it, maxItemChars) }
            .filter { it.isNotEmpty() }
            .take(maxItems)
            .toList()
        return cleaned.joinToString(prefix = "[", postfix = "]", separator = ",")
    }

    fun formatSuggestLog(
        query: String,
        inCity: String,
        isCategory: Boolean,
        timedOut: Boolean,
        sugError: String,
        rawSug: Int,
        keptSug: Int,
        droppedSugNoPt: Int,
        cityPoiError: String?,
        rawCityPoi: Int,
        keptCityPoi: Int,
        droppedCityPoiNoLoc: Int,
        nearbyError: String?,
        rawNearby: Int,
        keptNearby: Int,
        droppedNearbyNoLoc: Int,
        outCount: Int,
        droppedSugNames: List<String>,
        topNames: List<String>,
    ): String = buildString {
        append("suggest q=").append(sanitizeToken(query, 40))
        append(" city=").append(cityLabel(inCity))
        append(" cat=").append(isCategory)
        append(" timedOut=").append(timedOut)
        if (cityPoiError != null || rawCityPoi > 0 || keptCityPoi > 0) {
            append(" poiErr=").append(cityPoiError ?: "NONE")
            append(" rawPoi=").append(rawCityPoi)
            append(" poi=").append(keptCityPoi)
            append(" dropPoiNoLoc=").append(droppedCityPoiNoLoc)
        }
        append(" sugErr=").append(sugError)
        append(" rawSug=").append(rawSug)
        append(" sug=").append(keptSug)
        append(" dropNoPt=").append(droppedSugNoPt)
        if (nearbyError != null || rawNearby > 0 || keptNearby > 0) {
            append(" nearbyErr=").append(nearbyError ?: "NONE")
            append(" rawNearby=").append(rawNearby)
            append(" nearby=").append(keptNearby)
            append(" dropNearbyNoLoc=").append(droppedNearbyNoLoc)
        }
        append(" out=").append(outCount)
        append(" dropNames=").append(formatNames(droppedSugNames))
        append(" top=").append(formatNames(topNames))
    }

    fun formatSubmitLog(
        query: String,
        inCity: String,
        isCategory: Boolean,
        timedOut: Boolean,
        primaryError: String,
        rawPrimary: Int,
        keptPrimary: Int,
        droppedPrimaryNoLoc: Int,
        sugError: String,
        rawSug: Int,
        keptSug: Int,
        droppedSugNoPt: Int,
        outCount: Int,
        droppedSugNames: List<String>,
        topNames: List<String>,
    ): String = buildString {
        append("submit q=").append(sanitizeToken(query, 40))
        append(" city=").append(cityLabel(inCity))
        append(" cat=").append(isCategory)
        append(" timedOut=").append(timedOut)
        append(" primaryErr=").append(primaryError)
        append(" rawPrimary=").append(rawPrimary)
        append(" primary=").append(keptPrimary)
        append(" dropPrimaryNoLoc=").append(droppedPrimaryNoLoc)
        append(" sugErr=").append(sugError)
        append(" rawSug=").append(rawSug)
        append(" sug=").append(keptSug)
        append(" dropSugNoPt=").append(droppedSugNoPt)
        append(" out=").append(outCount)
        append(" dropSugNames=").append(formatNames(droppedSugNames))
        append(" top=").append(formatNames(topNames))
    }

    fun formatCityFallbackLog(
        query: String,
        region: String,
        poiError: String,
        rawPoi: Int,
        keptPoi: Int,
        droppedNoLoc: Int,
        outCount: Int,
        topNames: List<String>,
    ): String = buildString {
        append("cityFallback q=").append(sanitizeToken(query, 40))
        append(" region=").append(sanitizeToken(region, 24))
        append(" poiErr=").append(poiError)
        append(" rawPoi=").append(rawPoi)
        append(" poi=").append(keptPoi)
        append(" dropNoLoc=").append(droppedNoLoc)
        append(" out=").append(outCount)
        append(" top=").append(formatNames(topNames))
    }

    private fun sanitizeToken(raw: String, maxChars: Int): String {
        val compact = raw
            .replace('\n', ' ')
            .replace('\r', ' ')
            .replace('[', '(')
            .replace(']', ')')
            .replace(',', ' ')
            .trim()
        return if (compact.length <= maxChars) compact else compact.take(maxChars) + "…"
    }
}
