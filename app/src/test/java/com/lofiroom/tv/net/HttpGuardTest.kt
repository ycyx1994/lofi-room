package com.lofiroom.tv.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** LanServer 跨站请求闸纯逻辑（REVIEW-2026-12-14 #9）：同源判定 + 写方法集合 */
class HttpGuardTest {

    // ── needsCsrf：写方法集合 ─────────────────────────────

    @Test
    fun needsCsrf_write_methods_only() {
        assertTrue(HttpGuard.needsCsrf("POST"))
        assertTrue(HttpGuard.needsCsrf("PATCH"))
        assertTrue(HttpGuard.needsCsrf("DELETE"))
        assertFalse(HttpGuard.needsCsrf("GET"))
        assertFalse(HttpGuard.needsCsrf("OPTIONS"))
        assertFalse(HttpGuard.needsCsrf("HEAD"))
        assertFalse(HttpGuard.needsCsrf("PUT")) // 无 PUT 路由，不在闸内（与原实现一致）
    }

    // ── sameOrigin：Origin 优先，缺失回退 Referer ──────────

    @Test
    fun sameOrigin_origin_match_is_case_insensitive() {
        assertTrue(HttpGuard.sameOrigin("192.168.1.5:8788", "http://192.168.1.5:8788", null))
        assertTrue(HttpGuard.sameOrigin("192.168.1.5:8788", "HTTP://192.168.1.5:8788", null))
    }

    @Test
    fun sameOrigin_origin_mismatch_or_opaque_is_denied() {
        assertFalse(HttpGuard.sameOrigin("192.168.1.5:8788", "http://evil.com", null))
        assertFalse(HttpGuard.sameOrigin("192.168.1.5:8788", "null", null)) // 不透明源（沙箱 iframe 等）
        // Origin 有值就不再看 Referer：Referer 对也不能救
        assertFalse(HttpGuard.sameOrigin("192.168.1.5:8788", "http://evil.com", "http://192.168.1.5:8788/t/x/"))
    }

    @Test
    fun sameOrigin_falls_back_to_referer_origin_part() {
        // Referer 是整条 URL：摘 scheme://authority 再比对
        assertTrue(HttpGuard.sameOrigin("192.168.1.5:8788", null, "http://192.168.1.5:8788/t/abc123/index.html"))
        assertFalse(HttpGuard.sameOrigin("192.168.1.5:8788", null, "http://evil.com/t/abc123/"))
        assertFalse(HttpGuard.sameOrigin("192.168.1.5:8788", null, "not a url"))
        // 端口/协议都参与比对（本站恒 http）
        assertFalse(HttpGuard.sameOrigin("192.168.1.5:8788", null, "http://192.168.1.5:9999/t/abc/"))
        assertFalse(HttpGuard.sameOrigin("192.168.1.5:8788", null, "https://192.168.1.5:8788/t/abc/"))
    }

    @Test
    fun sameOrigin_no_origin_no_referer_is_script_and_allowed() {
        // curl 等脚本客户端：无 CSRF 面，放行（URL token 仍是必过凭证）
        assertTrue(HttpGuard.sameOrigin("192.168.1.5:8788", null, null))
    }

    @Test
    fun sameOrigin_missing_host_is_denied() {
        // 无 Host 头无法判定本站源：拒绝（与原实现一致）
        assertFalse(HttpGuard.sameOrigin(null, null, null))
        assertFalse(HttpGuard.sameOrigin(null, "http://x", null))
    }
}
