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

    @Test
    fun `budget floor prevents expensive units from hitting weight floor`() {
        // 复现真机日志：resBudget=161932，某自定义资源库存/收入=0，单位造价=6000。
        // 旧公式分母钳到 1 → burden=6000 → weight≈1/6001≈0.00017，再乘 0.45 到地板 0.04。
        val richFloor = 161932.0 * 0.05
        val poor = AiEconomy.rwxWeightForBudget(6000.0, 0.0, 0.0)          // floor=1
        val rich = AiEconomy.rwxWeightForBudget(6000.0, 0.0, 0.0, richFloor)
        assertTrue(poor < 0.01, "poor=$poor")
        assertTrue(rich > 0.5, "rich=$rich")
        assertTrue(rich > poor * 50, "rich=$rich poor=$poor")
    }

    @Test
    fun `budget floor does not change result when stock already exceeds it`() {
        // floor 只兜底：库存已超过 floor 时应按真实库存算，不改变结果。
        val withFloor = AiEconomy.rwxWeightForBudget(100.0, 500.0, 0.0, 200.0)
        val withoutFloor = AiEconomy.rwxWeightForBudget(100.0, 500.0, 0.0)
        assertEquals(withoutFloor, withFloor, 1e-9)
    }
}
