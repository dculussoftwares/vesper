package com.dculus.vesper.feature.devices

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeepingLastOnErrorTest {
    private fun listener(vararg rounds: List<String?>) =
        run {
            var round = 0
            flow {
                val values = rounds[round++]
                values.forEach { v -> if (v == null) error("listener dropped") else emit(v) }
            }
        }

    @Test
    fun `an error after data keeps the last value instead of the default`() =
        runTest {
            val out =
                listener(listOf("busy", null), listOf("busy-2"))
                    .keepingLastOnError("EMPTY", "usage")
                    .toList()
            assertEquals(listOf("busy", "busy-2"), out)
        }

    @Test
    fun `an error before any data shows the default once the listener is retried`() =
        runTest {
            val out =
                listener(listOf(null), listOf("busy"))
                    .keepingLastOnError("EMPTY", "usage")
                    .toList()
            assertEquals(listOf("EMPTY", "busy"), out)
        }
}
