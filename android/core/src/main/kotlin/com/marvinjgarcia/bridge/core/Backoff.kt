package com.marvinjgarcia.bridge.core

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * How long to wait between attempts: little at first, then more and more, to save battery. The
 * last wait is only for when nothing told the phone that the Mac was back.
 */
class Backoff {
    private var failures = 0

    fun next(): Duration = steps[failures.coerceAtMost(steps.lastIndex)].also { failures++ }

    fun reset() {
        failures = 0
    }

    /** Goes straight to the longest wait, when it is known that the Mac will not be there. */
    fun rest() {
        failures = steps.lastIndex
    }

    private companion object {
        val steps = listOf(
            1.seconds, 2.seconds, 5.seconds, 15.seconds, 30.seconds, 1.minutes, 2.minutes, 5.minutes, 15.minutes,
        )
    }
}
