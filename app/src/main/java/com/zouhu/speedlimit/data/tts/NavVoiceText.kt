package com.zouhu.speedlimit.data.tts

import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavUiState

/** Priority tier for self-built compact navigation cues. */
enum class NavCuePriority {
    /** Routine distance-band turn cue; same-turn progression never cuts off active speech. */
    TURN_DISTANCE,

    /** Immediate critical event (arrival / reroute) that interrupts ongoing speech. */
    CRITICAL,
}

/**
 * One spoken navigation cue.
 *
 * [key] is the dedupe identity: same key means "already announced, do not repeat".
 * It deliberately contains the distance *node*, not the raw distance, so a turn does
 * not re-announce on every metre change (Q-27 option B).
 */
data class NavVoiceCue(
    val key: String,
    val text: String,
    /** Stable identity of the junction/maneuver (excluding distance node); null for arrive/reroute. */
    val turnId: String? = null,
    /** Announcement bucket node (1000 / 500 / 200 / 50) for turn cues; null for arrive/reroute. */
    val nodeM: Int? = null,
    /** Raw distance in meters when generated; null for arrive/reroute. */
    val rawDistanceM: Int? = null,
    val priority: NavCuePriority = NavCuePriority.TURN_DISTANCE,
)

/**
 * Resolve `(dedupeNode, spokenDistanceM)` for a turn distance (Plan 1A).
 *
 * Uses 4 spacious driving bands (`1000 / 500 / 200 / 50`) instead of the old cramped
 * `100 -> 50` pair, and rounds the spoken distance to the actual remaining distance rather
 * than inflating it to the upper bucket boundary:
 * - Above 1000 m: silent until the first announcement band.
 * - 550..1000 m: single `1000` dedupe bucket; spoken distance rounded to nearest 100 m
 *   (`600..1000 m`).
 * - 501..549 m: folds into the `500` bucket (`500 m`) so starting near 520 m never
 *   double-announces upon crossing 500 m.
 * - 225..500 m: single `500` dedupe bucket; spoken distance rounded to nearest 50 m
 *   (`250..500 m`), so starting at 314 m speaks "前方300米" instead of "前方500米", and
 *   starting at 244 m speaks "前方250米" instead of "前方300米".
 * - 65..224 m: single `200` dedupe bucket; `200..224 m` folds to `200 m`, `100..199 m`
 *   rounds to nearest 50 m (`100 / 150 / 200 m`), and `65..99 m` rounds to nearest 10 m
 *   (`70 / 80 / 90 / 100 m`), so starting at 133 m speaks "前方150米" instead of "前方300米".
 * - 0..64 m: final `50` dedupe bucket (`50 m`); folding `51..64 m` prevents a 51 m start
 *   from announcing "100米" and immediately cutting off into "50米" one meter later, and
 *   gives ~1 s lead-in to absorb online TTS latency.
 */
internal fun resolveVoiceDistance(distanceM: Int): Pair<Int, Int>? {
    if (distanceM > 1000) return null
    val meters = distanceM.coerceAtLeast(0)
    return when {
        meters >= 550 -> {
            val spoken = (((meters + 50) / 100) * 100).coerceIn(600, 1000)
            1000 to spoken
        }
        meters > 500 -> 500 to 500
        meters >= 225 -> {
            val spoken = (((meters + 25) / 50) * 50).coerceIn(250, 500)
            500 to spoken
        }
        meters >= 200 -> 200 to 200
        meters >= 100 -> {
            val spoken = (((meters + 25) / 50) * 50).coerceIn(100, 200)
            200 to spoken
        }
        meters >= 65 -> {
            val spoken = (((meters + 5) / 10) * 10).coerceIn(70, 100)
            200 to spoken
        }
        else -> 50 to 50
    }
}

/**
 * Navigation instruction, independent of Compose.
 *
 * Moving this out of `CruiseScreen` is what lets the voice path keep running when the
 * Activity is stopped or the screen is locked (VA-F03).
 */
fun navVoiceCue(nav: NavUiState): NavVoiceCue? {
    if (nav.arrived) {
        return NavVoiceCue(
            key = "arrive",
            text = "已到达目的地",
            priority = NavCuePriority.CRITICAL,
        )
    }
    if (nav.reroute) {
        return NavVoiceCue(
            key = "reroute",
            text = "偏航，正在重新规划路线",
            priority = NavCuePriority.CRITICAL,
        )
    }
    val turn = nav.turn ?: return null
    val (node, spokenM) = resolveVoiceDistance(turn.distanceM) ?: return null
    val isArrive = turn.maneuver == NavManeuver.ARRIVE
    val road = if (isArrive) "目的地" else turn.roadName.trim()
    val text = when {
        isArrive -> "前方${spokenM}米，到达目的地"
        road.isNotEmpty() -> "前方${spokenM}米，${maneuverText(turn.maneuver)}进入$road"
        else -> "前方${spokenM}米，${maneuverText(turn.maneuver)}"
    }
    val turnId = "${turn.maneuver}|$road"
    return NavVoiceCue(
        key = "turn|$turnId|$node",
        text = text,
        turnId = turnId,
        nodeM = node,
        rawDistanceM = turn.distanceM.coerceAtLeast(0),
        priority = NavCuePriority.TURN_DISTANCE,
    )
}

fun maneuverText(m: NavManeuver): String = when (m) {
    NavManeuver.LEFT -> "左转"
    NavManeuver.RIGHT -> "右转"
    NavManeuver.UTURN -> "掉头"
    NavManeuver.SLIGHT_LEFT -> "稍向左转"
    NavManeuver.SLIGHT_RIGHT -> "稍向右转"
    NavManeuver.ROUNDABOUT -> "进入环岛"
    NavManeuver.ARRIVE -> "到达"
    NavManeuver.STRAIGHT -> "直行"
}
