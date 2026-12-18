package com.stackapp.stack.offbalance

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Counts accepted drops, independent of route changes and activity pauses. */
class RunSession(private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var ordinal = 0
    private var since = 0L
    private var properties = emptyMap<String, Any>()

    fun start(mode: Difficulty, trial: Int, touch: Boolean, preview: Boolean) {
        since = clock()
        properties = mapOf(
            "run_number" to ++ordinal,
            "difficulty" to mode.name.lowercase(),
            "trial_number" to trial + 1,
            "controls" to if (touch) "touch" else "tilt",
            "style_preview" to if (preview) 1 else 0
        )
    }

    fun fields(score: Int) = properties + mapOf(
        "layers" to score,
        "elapsed_seconds" to ((clock() - since) / 1000).coerceIn(0L, 3600L)
    )
}

data class Strain(val layer: Int = -1, val amount: Float = 0f)

/** Estimate where the load above a joint is approaching its support edge.
 * An advisory display only. Actual loss and score are decided by contacts.
 */
fun towerStrain(pieces: List<PiecePose>, previous: List<PiecePose>, dt: Float): Strain {
    var moment = 0f
    var total = 0f
    var result = Strain()
    for (i in pieces.lastIndex downTo 1) {
        val top = pieces[i]
        val lower = pieces[i-1]
        val weight = top.width * top.height
        total += weight
        moment += top.x * weight
        val old = previous.getOrNull(i)
        val drift = if (old != null && dt > 0f)
            ((top.x - lower.x - (old.x - previous[i-1].x)) / dt).coerceIn(-2f, 2f) else 0f
        val edge = lower.x - sin(lower.angle) * lower.height / 2
        val reach = (abs(cos(lower.angle)) * lower.width / 2).coerceAtLeast(.2f)
        val offset = (moment / total - edge + .12f * drift) / reach
        if (abs(offset) > abs(result.amount)) result = Strain(i, offset)
    }
    return result
}

fun nextTarget(score: Int, best: Int): Int {
    val milestone = (score / 5 + 1) * 5
    return if (best in score until milestone && best > 0) best + 1 else milestone
}
