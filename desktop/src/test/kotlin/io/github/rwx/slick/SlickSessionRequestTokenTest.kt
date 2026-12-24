package io.github.rwx.slick

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 回归测试：同地图重开新对局时，请求必须带上新的会话令牌，
 * 不能被 requestState 的“与上一次相同”去重逻辑吞掉，从而退回旧对局。
 */
class SlickSessionRequestTokenTest {

    @Test
    fun sameMapNewSessionTokenIsDistinctRequest() {
        val old = SlickSessionRequest.Map("maps/skirmish/test.tmx", sessionToken = 1L)
        val new = SlickSessionRequest.Map("maps/skirmish/test.tmx", sessionToken = 2L)
        assertFalse(old == new, "同地图的新对局必须与旧对局请求不相等")
    }

    @Test
    fun newSessionTokenIsDispatchedEvenAfterSameMapWasDispatched() {
        val state = SlickSessionRequestState()
        val old = SlickSessionRequest.Map("maps/skirmish/test.tmx", sessionToken = 1L)
        val new = SlickSessionRequest.Map("maps/skirmish/test.tmx", sessionToken = 2L)

        state.replace(old)
        assertEquals(old, state.nextDispatch())
        assertNull(state.nextDispatch(), "同一个请求只派发一次")

        // 同路径的新对局必须替换 desired 并重置 dispatched。
        assertTrue(state.synchronize(new))
        assertEquals(new, state.nextDispatch())
    }

    @Test
    fun sameTokenSynchronizeIsIdempotent() {
        val state = SlickSessionRequestState()
        val request = SlickSessionRequest.Map("maps/skirmish/test.tmx", sessionToken = 7L)
        state.replace(request)
        assertEquals(request, state.nextDispatch())
        assertFalse(state.synchronize(request), "同一局重复同步不应重置派发状态")
        assertNull(state.nextDispatch())
    }
}
