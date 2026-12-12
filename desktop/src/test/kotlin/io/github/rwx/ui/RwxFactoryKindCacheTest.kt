package io.github.rwx.ui

import com.corrodinggames.rts.game.ai.RwxFactoryKind
import io.github.rwx.ai.layout.BaseGridPlanner
import kotlin.test.Test
import kotlin.test.assertTrue

/** 回归测试：模组读取后工厂类型缓存能被主动预热，并且重复预热不会出错。 */
class RwxFactoryKindCacheTest {

    @Test
    fun `precache is repeatable`() {
        val first = RwxFactoryKind.precacheFactoryTypes()
        val second = RwxFactoryKind.precacheFactoryTypes()
        assertTrue(first >= 0, "first precache returned $first")
        assertTrue(second >= 0, "second precache returned $second")
    }

    @Test
    fun `invalidate then precache keeps subtype area readable`() {
        RwxFactoryKind.invalidateCache()
        assertTrue(RwxFactoryKind.precacheFactoryTypes() >= 0)
        assertTrue(RwxFactoryKind.subtypeAreaTiles(BaseGridPlanner.ROLE_PRODUCTION) >= 0)
    }
}
