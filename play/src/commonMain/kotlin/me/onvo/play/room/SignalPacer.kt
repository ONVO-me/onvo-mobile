package me.onvo.play.room

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.json.RawJSON
import me.onvo.play.network.inMilliseconds

/**
 * The budget of one socket for signals and paced movement. A renderer at 120 Hz never floods the
 * room, and only the latest value of a stream waits for its turn. The same as `move` and `pace`
 * in packages/onvo/src/index.ts.
 */
internal class SignalPacer {
    data class Item(
        val name: String,
        val data: RawJSON,
        /** The group it is meant for. */
        val scope: String?,
        /** Movement in 32 bits, sent at the room's rate. */
        val isCompact: Boolean,
    )

    enum class Decision {
        Send,

        /** It waits for the timer. A newer value of the same stream replaces it. */
        Queued,

        /** Four other streams are waiting already. */
        Dropped,
    }

    private val queue = ArrayList<Item>(MAX_QUEUED)
    private var credits = 1.0
    private var lastPace: Duration? = null
    private var rawCredits = MAX_RAW_CREDITS
    private var lastRefill = Duration.ZERO

    /** When to call [next]. Null while nothing waits. */
    var wait: Duration? = null
        private set

    /** @param rate movement updates a second that this seat may send. */
    fun offer(
        item: Item,
        now: Duration,
        rate: Double,
    ): Decision {
        if (queue.isEmpty()) {
            // Short bursts of plain signals go out at once.
            if (!item.isCompact) {
                refill(now)
                if (rawCredits >= 1) {
                    rawCredits -= 1
                    return Decision.Send
                }
            }
            earn(now, rate)
            if (spend()) return Decision.Send
        }
        val place = queue.indexOfFirst { it.name == item.name && it.scope == item.scope }
        when {
            place >= 0 -> queue[place] = item
            queue.size < MAX_QUEUED -> queue += item
            else -> return Decision.Dropped
        }
        if (wait == null) schedule(rate)
        return Decision.Queued
    }

    /** The timer fired: the item whose turn it is, if there is credit for one. */
    fun next(
        now: Duration,
        rate: Double,
    ): Item? {
        wait = null
        earn(now, rate)
        val item = if (queue.isNotEmpty() && spend()) queue.removeAt(0) else null
        if (queue.isNotEmpty()) schedule(rate)
        return item
    }

    private fun refill(now: Duration) {
        rawCredits = min(MAX_RAW_CREDITS, rawCredits + (now - lastRefill).inMilliseconds / 1000 * RAW_PER_SECOND)
        lastRefill = now
    }

    private fun earn(
        now: Duration,
        rate: Double,
    ) {
        refill(now)
        // One interval may be saved up, so a late frame does not delay every following pose.
        credits = lastPace?.let { min(2.0, credits + (now - it).inMilliseconds * rate / 1000) } ?: 1.0
        lastPace = now
    }

    private fun spend(): Boolean {
        if (credits < 1 || rawCredits < 1) return false
        credits -= 1
        rawCredits -= 1
        return true
    }

    private fun schedule(rate: Double) {
        val milliseconds = max((1 - credits) * 1000 / rate, (1 - rawCredits) * 1000 / RAW_PER_SECOND)
        wait = max(1.0, ceil(milliseconds)).toLong().milliseconds
    }

    private companion object {
        const val MAX_QUEUED = 4
        const val MAX_RAW_CREDITS = 30.0
        const val RAW_PER_SECOND = 30.0
    }
}

/** The room's budget is shared by everybody who plays. Old servers do not send one. */
internal val RoomSnapshot.signalRate: Double
    get() {
        val rates = rates ?: return 15.0
        // A rate of zero would never let the queue move again.
        return max(0.1, min(rates.playerHz, rates.roomHz / max(1, listing.playing)))
    }
