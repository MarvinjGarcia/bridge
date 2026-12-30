package com.marvinjgarcia.bridge.core

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** How long to wait between attempts: little at first, then more and more, to save battery. */
class Backoff {
    private var failures = 0

    fun next(): Duration = steps[failures.coerceAtMost(steps.lastIndex)].also { failures++ }

    fun reset() {
        failures = 0
    }

    private companion object {
        val steps = listOf(1.seconds, 2.seconds, 5.seconds, 15.seconds, 30.seconds, 1.minutes, 2.minutes, 5.minutes)
    }
}
