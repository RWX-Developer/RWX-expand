package io.github.rwx.ui

import io.github.rwx.ai.node.AiBlackboard
import io.github.rwx.ai.node.UpgradeDecisionNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AiNodeTest {

    @Test
    fun `chance matches legacy formula at default config`() {
        val (count, price, expected) = Triple(1.0f, 2000.0f, 19)
        assertEquals(expected, UpgradeDecisionNode.chancePct(count, price))
    }

    @Test
    fun `chance grows with building count and clamps to max`() {
        val low = UpgradeDecisionNode.chancePct(1.0f, 0.0f)
        val high = UpgradeDecisionNode.chancePct(12.0f, 0.0f)
        val capped = UpgradeDecisionNode.chancePct(999.0f, 0.0f)
        assertTrue(high > low)
        assertEquals(90, capped)
    }

    @Test
    fun `chance shrinks with price but never below floor`() {
        val cheap = UpgradeDecisionNode.chancePct(1.0f, 0.0f)
        val pricey = UpgradeDecisionNode.chancePct(1.0f, 40000.0f)
        val floor = UpgradeDecisionNode.chancePct(0.0f, 999999.0f)
        assertTrue(pricey < cheap)
        assertEquals(3, floor)
    }

    @Test
    fun `chance handles negative and zero inputs`() {
        assertEquals(12, UpgradeDecisionNode.chancePct(0.0f, 0.0f))
        assertEquals(12, UpgradeDecisionNode.chancePct(-5.0f, -1.0f))
    }

    @Test
    fun `node tick writes chance into blackboard`() {
        val board = AiBlackboard(1, 1000L)
        board.upgradeCount = 1.0f
        board.upgradePriceSum = 2000.0f
        val node = UpgradeDecisionNode()
        node.tick(board, 2000L)
        assertEquals(19, board.upgradeChancePct)
        assertEquals(2000L, board.nowMs)
    }

    @Test
    fun `blackboard clamps upgrade fields`() {
        val board = AiBlackboard()
        board.upgradeCount = -3.0f
        board.upgradePriceSum = -100.0f
        board.upgradeChancePct = 250
        board.clampUpgrade()
        assertEquals(0.0f, board.upgradeCount)
        assertEquals(0.0f, board.upgradePriceSum)
        assertEquals(100, board.upgradeChancePct)
    }
}
