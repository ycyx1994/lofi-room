package com.lofiroom.tv.ui

/**
 * WallpaperView 切换状态机的纯决策逻辑（REVIEW-2026-12-14 #8）。
 *
 * 历史上 #24（应用竞态改道）、#25（坏图跳过/落点校正）、#1/#P1（防重入）全出在
 * show()/advance()/replayPending() 的收尾分支交错上。这里把「读状态 → 判分支」抽成
 * 纯函数：View 只负责执行结果（解码/回收/上屏/回调），状态机分支可脱离 Android 跑 JVM 单测。
 * 语义与抽离前一字不差——本重构不改行为。
 */
internal object WallpaperSwitchLogic {

    /**
     * 坏图环形跳过（#25）：从 [start] 起最多试 [List.size] 次，返回第一张解得开的
     * （下标 + 解码结果）；整圈全坏或空列表返回 null。
     * 落点语义（调用方）：有解 → 真上屏才把 index 移到该下标；全坏 → 保持原目标用于收尾校正。
     */
    fun <T, R : Any> firstDecoded(list: List<T>, start: Int, decode: (T) -> R?): Pair<Int, R>? {
        if (list.isEmpty()) return null
        var i = start
        repeat(list.size) {
            decode(list[i])?.let { return i to it }
            i = (i + 1) % list.size
        }
        return null
    }

    /** show() 入口决策（优先级即声明顺序：越界暂存补发 > 溶解中暂存 > 同图早退 > 成交） */
    enum class ShowEntry { STASH_RELOAD, STASH_FINISH, SAME, PROCEED }

    /**
     * @param hasCurrent 当前是否已有上屏位图——#25：首图全坏时 index 停在 0，
     *  `target == index` 不应再判"已经是这张"（否则永远换不动）。
     */
    fun showEntry(
        target: Int,
        namesSize: Int,
        index: Int,
        hasCurrent: Boolean,
        advancing: Boolean,
        force: Boolean
    ): ShowEntry = when {
        target !in 0 until namesSize -> ShowEntry.STASH_RELOAD
        advancing -> ShowEntry.STASH_FINISH
        !force && target == index && hasCurrent -> ShowEntry.SAME
        else -> ShowEntry.PROCEED
    }

    /** show() 收尾动作：改道 / 放弃（View 已停止）/ 失败校正 / 上屏 */
    enum class FinishAction { REDIRECT, ABANDON, CORRECT, DISPLAY }

    /**
     * show() 收尾决策。
     * [pending] 为收尾瞬间读到的暂存意图；[clearPending] 为真时调用方把暂存清空——
     * 原语义是「暂存恰为本次落点 = 意图已满足」先清空再分支，改道分支也清空。
     */
    data class Finish(val action: FinishAction, val redirectTarget: Int = -1, val clearPending: Boolean)

    /**
     * 优先级：改道（须 running 且暂存有效且 ≠ 本次落点）> 停止 > 失败校正 > 上屏。
     * [applied] 是坏图跳过后实际落点；[decodeOk] 为 false 时解码全坏，回调校正撤销调用方乐观置位。
     */
    fun showFinish(running: Boolean, pending: Int, applied: Int, decodeOk: Boolean, namesSize: Int): Finish {
        val satisfied = pending == applied // 意图已满足：无论走哪个分支都要清暂存（原「先清后分支」语义）
        return when {
            running && pending >= 0 && pending != applied && pending in 0 until namesSize ->
                Finish(FinishAction.REDIRECT, redirectTarget = pending, clearPending = true)
            !running -> Finish(FinishAction.ABANDON, clearPending = satisfied)
            !decodeOk -> Finish(FinishAction.CORRECT, clearPending = satisfied)
            else -> Finish(FinishAction.DISPLAY, clearPending = satisfied)
        }
    }

    /** advance() 收尾动作：让位改道 / 放弃 / 失败（可能退避）/ 上屏 */
    enum class AdvanceAction { REDIRECT, ABANDON, FAIL, DISPLAY }

    data class AdvanceFinish(
        val action: AdvanceAction,
        val redirectTarget: Int = -1,
        val clearPending: Boolean,
        val backoff: Boolean = false
    )

    /**
     * advance() 收尾决策。与 show() 的差异（保持原语义，勿"顺手对齐"）：
     * - 改道判定不比对落点（落点可能是坏图跳过后的下一张，与暂存相等也照走 show）；
     * - 失败不回校正回调而是 failStreak++，整轮全坏才退避（backoff，防坏资产忙循环）；
     * - 暂存只在改道分支清空。
     */
    fun advanceFinish(running: Boolean, pending: Int, decodeOk: Boolean, failStreak: Int, namesSize: Int): AdvanceFinish {
        return when {
            running && pending >= 0 && pending in 0 until namesSize ->
                AdvanceFinish(AdvanceAction.REDIRECT, redirectTarget = pending, clearPending = true)
            !running -> AdvanceFinish(AdvanceAction.ABANDON, clearPending = false)
            !decodeOk -> AdvanceFinish(AdvanceAction.FAIL, clearPending = false, backoff = failStreak + 1 >= namesSize)
            else -> AdvanceFinish(AdvanceAction.DISPLAY, clearPending = false)
        }
    }

    /** replayPending() 决策：无暂存 → NONE；暂存越界（已删/非法）→ CORRECT（回校正回调）；有效 → SHOW */
    enum class ReplayAction { NONE, CORRECT, SHOW }

    fun replay(pending: Int, namesSize: Int): ReplayAction = when {
        pending < 0 -> ReplayAction.NONE
        pending !in 0 until namesSize -> ReplayAction.CORRECT
        else -> ReplayAction.SHOW
    }

    /**
     * 静止段延后唤醒时长（P2-1）：autoRotate 待触发则睡到到点附近（夹在 [minMs, [maxMs]]），
     * 无定时事件（或已到点）只留兜底心跳 [maxMs]。
     */
    fun idleDelayMs(switchAtMs: Long, autoRotate: Boolean, elapsed: Long, holdMs: Long, minMs: Long, maxMs: Long): Long {
        val raw = if (switchAtMs > 0 && autoRotate && elapsed < holdMs) holdMs - elapsed else maxMs
        return raw.coerceIn(minMs, maxMs)
    }
}
