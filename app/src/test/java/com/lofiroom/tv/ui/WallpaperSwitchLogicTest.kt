package com.lofiroom.tv.ui

import com.lofiroom.tv.ui.WallpaperSwitchLogic.ReplayAction
import com.lofiroom.tv.ui.WallpaperSwitchLogic.ShowEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WallpaperView 切换状态机纯逻辑（REVIEW-2026-12-14 #8）。
 * 重点覆盖历次出 bug 的分支交错：#24 改道、#25 坏图跳过/落点、防重入、失败退避。
 */
class WallpaperSwitchLogicTest {

    // ── firstDecoded：坏图环形跳过（#25）────────────────────

    @Test
    fun firstDecoded_skips_bad_and_wraps_around() {
        val list = listOf("a", "b", "c", "d")
        fun decode(s: String) = if (s == "b" || s == "d") s.uppercase() else null
        // 从 a 起：a 坏 → 命中 b（不回绕）
        assertEquals(1 to "B", WallpaperSwitchLogic.firstDecoded(list, 0) { decode(it) })
        // 从 c 起：c 坏 → 命中 d（不回绕）
        assertEquals(3 to "D", WallpaperSwitchLogic.firstDecoded(list, 2) { decode(it) })
        // 从 d 起：d 本身可解，直接命中
        assertEquals(3 to "D", WallpaperSwitchLogic.firstDecoded(list, 3) { decode(it) })
        // 只留 b 可解：从 d 起 d/a 坏，回绕命中 b
        assertEquals(1 to "B", WallpaperSwitchLogic.firstDecoded(list, 3) { if (it == "b") it.uppercase() else null })
    }

    @Test
    fun firstDecoded_all_bad_returns_null_and_tries_exactly_one_round() {
        var calls = 0
        val out = WallpaperSwitchLogic.firstDecoded(listOf(1, 2, 3), 1) { calls++; null }
        assertNull(out)
        assertEquals(3, calls) // 整圈恰好一轮，不忙循环
    }

    @Test
    fun firstDecoded_empty_list_is_null() {
        assertNull(WallpaperSwitchLogic.firstDecoded(emptyList<Int>(), 0) { it })
    }

    // ── showEntry：入口优先级（越界 > 防重入 > 同图早退）────

    @Test
    fun showEntry_precedence_out_of_bounds_then_advancing_then_same() {
        // 越界最优先（即便 advancing）
        assertEquals(ShowEntry.STASH_RELOAD, WallpaperSwitchLogic.showEntry(9, 4, 1, true, true, false))
        // advancing 优先于同图早退
        assertEquals(ShowEntry.STASH_FINISH, WallpaperSwitchLogic.showEntry(1, 4, 1, true, true, false))
        // 同图 + 有当前图 → 早退
        assertEquals(ShowEntry.SAME, WallpaperSwitchLogic.showEntry(1, 4, 1, true, false, false))
        // force 压过同图
        assertEquals(ShowEntry.PROCEED, WallpaperSwitchLogic.showEntry(1, 4, 1, true, false, true))
    }

    @Test
    fun showEntry_same_target_without_current_is_not_same() {
        // #25 回归：首图全坏时 index 停在 0 且无 current，target==index 必须继续走
        //（否则 show(0) 永远早退，"换不过去"）
        val r = WallpaperSwitchLogic.showEntry(0, 5, 0, hasCurrent = false, advancing = false, force = false)
        assertEquals(WallpaperSwitchLogic.ShowEntry.PROCEED, r)
    }

    // ── showFinish：收尾优先级（改道 > 停止 > 校正 > 上屏）──

    @Test
    fun showFinish_redirect_beats_everything_when_running() {
        val f = WallpaperSwitchLogic.showFinish(running = true, pending = 3, applied = 1, decodeOk = true, namesSize = 5)
        assertEquals(WallpaperSwitchLogic.FinishAction.REDIRECT, f.action)
        assertEquals(3, f.redirectTarget)
        assertTrue(f.clearPending)
    }

    @Test
    fun showFinish_pending_equal_applied_is_satisfied_and_clears() {
        // 暂存恰为落点 = 意图已满足：清暂存且正常上屏（不改道）
        val f = WallpaperSwitchLogic.showFinish(running = true, pending = 2, applied = 2, decodeOk = true, namesSize = 5)
        assertEquals(WallpaperSwitchLogic.FinishAction.DISPLAY, f.action)
        assertTrue(f.clearPending)
        // 解码失败时仍清暂存（已满足），走校正
        val f2 = WallpaperSwitchLogic.showFinish(running = true, pending = 2, applied = 2, decodeOk = false, namesSize = 5)
        assertEquals(WallpaperSwitchLogic.FinishAction.CORRECT, f2.action)
        assertTrue(f2.clearPending)
    }

    @Test
    fun showFinish_running_false_is_abandon() {
        val f = WallpaperSwitchLogic.showFinish(running = false, pending = -1, applied = 1, decodeOk = true, namesSize = 5)
        assertEquals(WallpaperSwitchLogic.FinishAction.ABANDON, f.action)
        assertFalse(f.clearPending) // 无暂存不涉及清空
        // 原语义「先清后分支」：!running 时若暂存恰为落点也要清
        val f2 = WallpaperSwitchLogic.showFinish(running = false, pending = 1, applied = 1, decodeOk = true, namesSize = 5)
        assertEquals(WallpaperSwitchLogic.FinishAction.ABANDON, f2.action)
        assertTrue(f2.clearPending)
    }

    @Test
    fun showFinish_pending_out_of_bounds_does_not_redirect() {
        // 暂存越界（刚删的图）：不改道，按常规收尾（上屏/校正），暂存留待 replay 清理
        val f = WallpaperSwitchLogic.showFinish(running = true, pending = 9, applied = 1, decodeOk = true, namesSize = 5)
        assertEquals(WallpaperSwitchLogic.FinishAction.DISPLAY, f.action)
        assertFalse(f.clearPending)
    }

    @Test
    fun showFinish_decode_fail_is_correct() {
        val f = WallpaperSwitchLogic.showFinish(running = true, pending = -1, applied = 1, decodeOk = false, namesSize = 5)
        assertEquals(WallpaperSwitchLogic.FinishAction.CORRECT, f.action)
    }

    // ── advanceFinish：与 show 的差异（不比落点、失败退避）──

    @Test
    fun advanceFinish_redirects_regardless_of_landing() {
        // 与 show() 不同：落点可能已被坏图跳过，暂存即使等于落点也照走改道（原语义）
        val f = WallpaperSwitchLogic.advanceFinish(running = true, pending = 2, decodeOk = true, failStreak = 0, namesSize = 5)
        assertEquals(WallpaperSwitchLogic.AdvanceAction.REDIRECT, f.action)
        assertEquals(2, f.redirectTarget)
        assertTrue(f.clearPending) // 暂存只在改道分支清空
    }

    @Test
    fun advanceFinish_fail_backs_off_only_after_full_round() {
        // namesSize=3：连续失败 2 次不退避，第 3 次（整轮全坏）才退避
        val f1 = WallpaperSwitchLogic.advanceFinish(true, -1, decodeOk = false, failStreak = 1, namesSize = 3)
        assertEquals(WallpaperSwitchLogic.AdvanceAction.FAIL, f1.action)
        assertFalse(f1.backoff)
        val f2 = WallpaperSwitchLogic.advanceFinish(true, -1, decodeOk = false, failStreak = 2, namesSize = 3)
        assertTrue(f2.backoff)
    }

    @Test
    fun advanceFinish_display_resets_streak_and_abandon_keeps_pending() {
        val f = WallpaperSwitchLogic.advanceFinish(true, -1, decodeOk = true, failStreak = 2, namesSize = 3)
        assertEquals(WallpaperSwitchLogic.AdvanceAction.DISPLAY, f.action)
        assertFalse(f.clearPending)
        // !running：放弃，且不替调用方清暂存（与 show 的 satisfied 语义不同，保持原样）
        val f2 = WallpaperSwitchLogic.advanceFinish(false, 2, decodeOk = true, failStreak = 0, namesSize = 3)
        assertEquals(WallpaperSwitchLogic.AdvanceAction.ABANDON, f2.action)
        assertFalse(f2.clearPending)
    }

    // ── replay：暂存补发 ──────────────────────────────────

    @Test
    fun replay_none_correct_show() {
        assertEquals(ReplayAction.NONE, WallpaperSwitchLogic.replay(-1, 5))
        assertEquals(ReplayAction.CORRECT, WallpaperSwitchLogic.replay(9, 5)) // 越界（已删/非法）→ 校正
        assertEquals(ReplayAction.SHOW, WallpaperSwitchLogic.replay(3, 5))
    }

    // ── idleDelayMs：静止段延后唤醒（P2-1）────────────────

    @Test
    fun idleDelayMs_sleeps_until_hold_when_auto_rotate_pending() {
        val minMs = 200L
        val maxMs = 30_000L
        // 剩 10s → 睡到到点
        assertEquals(10_000L, WallpaperSwitchLogic.idleDelayMs(100L, true, 890_000L, 900_000L, minMs, maxMs))
        // 剩 1ms → 夹到下限，防到点瞬间 spin
        assertEquals(minMs, WallpaperSwitchLogic.idleDelayMs(100L, true, 899_999L, 900_000L, minMs, maxMs))
        // 剩 10min → 夹到上限（醒来复查，不睡过头漏事件）
        assertEquals(maxMs, WallpaperSwitchLogic.idleDelayMs(100L, true, 300_000L, 900_000L, minMs, maxMs))
    }

    @Test
    fun idleDelayMs_no_timer_heartbeat_is_max() {
        val (minMs, maxMs) = 200L to 30_000L
        assertEquals(maxMs, WallpaperSwitchLogic.idleDelayMs(100L, false, 5_000L, 900_000L, minMs, maxMs)) // autoRotate 关
        assertEquals(maxMs, WallpaperSwitchLogic.idleDelayMs(-1L, true, 0L, 900_000L, minMs, maxMs))       // 未武装定时器
        assertEquals(maxMs, WallpaperSwitchLogic.idleDelayMs(100L, true, 900_001L, 900_000L, minMs, maxMs)) // 已到点
    }
}
