package com.lofiroom.tv.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 版本号白名单 + 数值版本比较（UpdateChecker 纯逻辑部分） */
class UpdateCheckerTest {

    // ── parseVersion：版本号白名单（防劫持页/脏数据冒充版本号） ──

    @Test
    fun parseVersion_accepts_plain_versions() {
        assertEquals("1.8", UpdateChecker.parseVersion("1.8"))
        assertEquals("2.0.1", UpdateChecker.parseVersion("2.0.1"))
        assertEquals("1.8.0.2", UpdateChecker.parseVersion("1.8.0.2"))
    }

    @Test
    fun parseVersion_accepts_v_prefix_and_trims_whitespace() {
        assertEquals("1.9", UpdateChecker.parseVersion("v1.9"))
        assertEquals("1.9", UpdateChecker.parseVersion("  v1.9 \n"))
    }

    @Test
    fun parseVersion_rejects_non_version_text() {
        assertNull(UpdateChecker.parseVersion(""))                    // 空响应
        assertNull(UpdateChecker.parseVersion("<html>302 Found</html>")) // 劫持页
        assertNull(UpdateChecker.parseVersion("latest"))              // 非版本文本
        assertNull(UpdateChecker.parseVersion("1.8\n<script>"))       // 尾随注入
        assertNull(UpdateChecker.parseVersion("1..8"))                // 脏数据
        assertNull(UpdateChecker.parseVersion("1.8-beta"))            // 预发布后缀不收
        assertNull(UpdateChecker.parseVersion("v"))                   // 只有前缀
        assertNull(UpdateChecker.parseVersion("1.8.0.0.1"))           // 超 4 段
    }

    // ── hasUpdate：数值分段比较 ──

    @Test
    fun hasUpdate_numeric_segment_compare() {
        assertTrue(UpdateChecker.hasUpdate("1.8", "1.9"))
        assertTrue(UpdateChecker.hasUpdate("1.9", "1.10"))  // 数值比较：1.10 > 1.9
        assertTrue(UpdateChecker.hasUpdate("1.8", "2.0"))
        assertTrue(UpdateChecker.hasUpdate("1.8", "1.8.1"))
        assertFalse(UpdateChecker.hasUpdate("1.8", "1.8"))   // 相等无更新
        assertFalse(UpdateChecker.hasUpdate("1.10", "1.9"))
        assertFalse(UpdateChecker.hasUpdate("2.0", "1.99"))
    }

    @Test
    fun hasUpdate_handles_v_prefix_and_missing_segments() {
        assertTrue(UpdateChecker.hasUpdate("1.8", "v1.9"))
        assertTrue(UpdateChecker.hasUpdate("v1.8", "1.9"))
        assertTrue(UpdateChecker.hasUpdate("1", "1.0.1"))
        assertFalse(UpdateChecker.hasUpdate("1.0.1", "1"))
        assertFalse(UpdateChecker.hasUpdate("1.0", "1"))     // 缺段补 0 比较
    }

    // ── isTrustedUrl：网络请求目标白名单（REVIEW-2026-12-14 #2）──

    @Test
    fun isTrustedUrl_allows_github_family_and_mirror() {
        // GitHub 控制的域（含子域）+ 本项目 R2 镜像桶 host 放行
        assertTrue(UpdateChecker.isTrustedUrl("https://github.com/ycyx1994/lofi-room/releases/download/v1/lofiroom-latest.apk"))
        assertTrue(UpdateChecker.isTrustedUrl("https://objects.githubusercontent.com/github-production-release-asset-2/x.apk"))
        assertTrue(UpdateChecker.isTrustedUrl("https://api.github.com/repos/ycyx1994/lofi-room/releases/latest"))
        assertTrue(UpdateChecker.isTrustedUrl("https://pub-099f4cba787b49ee8c5b91f97b51bb2b.r2.dev/lofiroom/lofiroom-latest.apk"))
    }

    @Test
    fun isTrustedUrl_rejects_wrong_host_scheme_and_port() {
        assertFalse(UpdateChecker.isTrustedUrl("http://github.com/a.apk"))          // 明文拒
        assertFalse(UpdateChecker.isTrustedUrl("https://evil.com/a.apk"))           // 任意域拒
        assertFalse(UpdateChecker.isTrustedUrl("https://github.com.evil.com/a.apk")) // 尾缀伪装拒
        assertFalse(UpdateChecker.isTrustedUrl("https://evil-github.com/a.apk"))     // 前缀伪装拒
        assertFalse(UpdateChecker.isTrustedUrl("https://github.com:8443/a.apk"))     // 非默认端口拒
        // r2.dev 任意外人可建桶：只信本项目镜像 host，别的桶域不放行
        assertFalse(UpdateChecker.isTrustedUrl("https://pub-0123456789abcdef0123456789abcdef.r2.dev/lofiroom/a.apk"))
        assertFalse(UpdateChecker.isTrustedUrl("not a url"))
    }
}
