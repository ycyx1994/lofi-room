package com.lofiroom.tv.net

/**
 * LanServer 跨站请求闸的纯逻辑（REVIEW-2026-12-14 #9）。
 *
 * 写方法（POST/PATCH/DELETE）必须过同源校验，防恶意网页借用户浏览器改库（CSRF）。
 * 只做字符串判断，不碰 NanoHTTPD/Context，可 JVM 单测。语义与原 LanServer.sameOriginOk 一字不差。
 */
internal object HttpGuard {

    /** 从完整 URL 提取 scheme://authority（Referer 是整条 URL，要先摘源再比对） */
    private val ORIGIN_FROM_URL = Regex("^https?://[^/?#]+", RegexOption.IGNORE_CASE)

    /** 需要同源闸的方法：只放会改库的写方法；GET 读口靠 URL token 凭证 */
    fun needsCsrf(method: String): Boolean =
        method == "POST" || method == "PATCH" || method == "DELETE"

    /**
     * 同源校验：Origin（有则优先）或 Referer 的源必须等于本站源（`http://<Host 头>`）。
     * - 恶意网页的请求带对方 Origin/Referer → 拒（CSRF：借用户浏览器 POST/DELETE/PATCH 改库）；
     * - "null" 等不透明源按不匹配拒绝；
     * - 两者皆无 = 非浏览器客户端（curl 等脚本），无 CSRF 面，放行——URL token 仍是必过凭证；
     * - Host 头缺失无法判定本站源，拒绝。
     */
    fun sameOrigin(host: String?, origin: String?, referer: String?): Boolean {
        val self = "http://${host ?: return false}"
        if (origin != null) return origin.equals(self, ignoreCase = true)
        val ref = referer ?: return true
        return ORIGIN_FROM_URL.find(ref.trim())?.value.equals(self, ignoreCase = true)
    }
}
