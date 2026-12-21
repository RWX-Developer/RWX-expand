package io.github.rwx.ui

import io.github.rwx.input.MultiTouchPointerState
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 回归测试：Android 触摸快照（MotionEvent.getButtonState() 恒为 0）下，
 * 主指针必须映射成鼠标左键位 1，否则 findTouchPointerIndex(1) / isMouseButtonPressed(1)
 * 永远为 false，单指框选与依赖键位的触屏交互会全部失效。
 */
class MultiTouchPointerStateTest {

    private fun press(state: MultiTouchPointerState, count: Int) {
        val xs = FloatArray(count) { 10f + it }
        val ys = FloatArray(count) { 20f + it }
        state.processTouchSnapshot(xs, ys, count, true, 0)
    }

    @Test
    fun `primary touch pointer maps to left button`() {
        val state = MultiTouchPointerState()
        press(state, 1)
        assertEquals(1, state.getPointerIndices()[0], "主指针应映射为键位 1")
        assertEquals(-1, state.getPointerIndices()[1], "未按下的指针位应为 -1")
    }

    @Test
    fun `secondary touch pointer does not claim left button`() {
        val state = MultiTouchPointerState()
        press(state, 2)
        assertEquals(1, state.getPointerIndices()[0])
        assertEquals(0, state.getPointerIndices()[1])
        state.updateState()
        assertEquals(1, state.getPointerIndices()[0])
    }

    @Test
    fun `release keeps button for one frame then clears pointer indices`() {
        val state = MultiTouchPointerState()
        press(state, 1)
        state.updateState()
        assertEquals(1, state.getPointerIndices()[0])

        // 抬起：这一帧 findTouchPointerIndex(1) 仍应命中（与桌面 processEvent 语义一致）
        state.processTouchSnapshot(floatArrayOf(10f), floatArrayOf(20f), 1, false, 0)
        assertEquals(1, state.getPointerIndices()[0])
        state.updateState()
        assertEquals(1, state.getPointerIndices()[0], "抬起首帧保持键位")
        state.updateState()
        assertEquals(-1, state.getPointerIndices()[0], "第二帧 updateState 后清空")
    }

    @Test
    fun `cancel clears all pointer indices`() {
        val state = MultiTouchPointerState()
        press(state, 1)
        state.updateState()
        state.processTouchSnapshot(FloatArray(1), FloatArray(1), 0, false, 0)
        assertEquals(-1, state.getPointerIndices()[0])
    }
}
