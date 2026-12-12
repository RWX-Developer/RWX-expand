package io.github.rwx.ui

import com.corrodinggames.rts.game.ai.AiEconomy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AiEconomyTest {

    @Test
    fun `deficit is zero when stock covers cost`() {
        assertEquals(0.0, AiEconomy.rwxDeficitFor(100.0, 100.0))
        assertEquals(0.0, AiEconomy.rwxDeficitFor(100.0, 250.0))
        assertEquals(40.0, AiEconomy.rwxDeficitFor(100.0, 60.0))
    }

    @Test
    fun `cost weight drops when the budget cannot cover the cost`() {
        val rich = AiEconomy.rwxWeightForBudget(100.0, 500.0, 0.0)
        val poor = AiEconomy.rwxWeightForBudget(100.0, 0.0, 0.0)
        assertTrue(rich > poor, "rich=$rich poor=$poor")
        assertTrue(poor > 0.0, "weight must stay positive")
    }

    @Test
    fun `income prevents a temporary shortage from becoming a permanent veto`() {
        val noIncome = AiEconomy.rwxWeightForBudget(100.0, 0.0, 0.0)
        val withIncome = AiEconomy.rwxWeightForBudget(100.0, 0.0, 2.0)
        assertTrue(withIncome > noIncome, "noIncome=$noIncome withIncome=$withIncome")
    }

    @Test
    fun `zero cost never gets penalized`() {
        assertEquals(1.0, AiEconomy.rwxWeightForBudget(0.0, 0.0, 0.0))
        assertEquals(0.0, AiEconomy.rwxDeficitFor(0.0, 0.0))
    }
}
