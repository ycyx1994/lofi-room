package com.lofiroom.tv.net

/**
 * LanServer 路由表的纯分类（REVIEW-2026-12-14 #9）：(path, method) → [Route]，
 * 与 route() 分发一一对应。路径解析与错误码归属（id 非数字 → 400「id 无效」而非 404）
 * 在这里定死；副作用（H5 回调/读写库/参数校验）留在 LanServer 分发。可 JVM 单测。
 *
 * 注意保留两个历史语义，勿"顺手修正"：
 * - `api/{任意}/{非数字}` 一律 400 BadId（先解析 id 再匹配分支，与原实现同序）；
 * - 尾斜杠（`api/state/`）不与 `api/state` 等价，按段解析落 BadId/NotFound。
 */
internal object ApiRoute {

    sealed class Route {
        /** 管理页（GET 空路径） */
        object Index : Route()

        /** api/thumbs/wall/{id} */
        data class Thumb(val id: Int) : Route()

        object State : Route()
        object Export : Route()
        object Import : Route()
        object Wallpapers : Route()
        object UploadWall : Route()
        object Tracks : Route()
        object UploadTrack : Route()

        /** api/wallpapers/{id}/apply · api/wallpapers/{id} */
        data class ApplyWall(val id: Int) : Route()
        data class DeleteWall(val id: Int) : Route()

        /** api/tracks/{id}[/play|/move] · api/tracks/{id}（PATCH 改名 / DELETE） */
        data class PlayTrack(val id: Int) : Route()
        data class MoveTrack(val id: Int) : Route()
        data class RenameTrack(val id: Int) : Route()
        data class DeleteTrack(val id: Int) : Route()

        /** id 段非数字：原实现回 400 "id 无效"（不是 404，保持一致） */
        object BadId : Route()
        object NotFound : Route()
    }

    fun classify(path: String, method: String): Route {
        if (path.isEmpty() && method == "GET") return Route.Index
        val seg = path.split('/')
        // api/thumbs/wall/{id}
        if (seg.size == 4 && seg[0] == "api" && seg[1] == "thumbs" && seg[2] == "wall" && method == "GET") {
            return Route.Thumb(seg[3].toIntOrNull() ?: return Route.BadId)
        }
        when {
            path == "api/state" && method == "GET" -> return Route.State
            path == "api/export" && method == "GET" -> return Route.Export
            path == "api/import" && method == "POST" -> return Route.Import
            path == "api/wallpapers" && method == "GET" -> return Route.Wallpapers
            path == "api/wallpapers" && method == "POST" -> return Route.UploadWall
            path == "api/tracks" && method == "GET" -> return Route.Tracks
            path == "api/tracks" && method == "POST" -> return Route.UploadTrack
        }
        // api/wallpapers/{id}/apply · api/wallpapers/{id} · api/tracks/{id}[/play|/move]
        if (seg.size >= 3 && seg[0] == "api") {
            // 原序：id 先解析、无效即 400，未轮到分支匹配（历史语义，见头注释）
            val id = seg[2].toIntOrNull() ?: return Route.BadId
            return when {
                seg[1] == "wallpapers" && seg.size == 4 && seg[3] == "apply" && method == "POST" -> Route.ApplyWall(id)
                seg[1] == "wallpapers" && seg.size == 3 && method == "DELETE" -> Route.DeleteWall(id)
                seg[1] == "tracks" && seg.size == 4 && seg[3] == "play" && method == "POST" -> Route.PlayTrack(id)
                seg[1] == "tracks" && seg.size == 4 && seg[3] == "move" && method == "POST" -> Route.MoveTrack(id)
                seg[1] == "tracks" && seg.size == 3 && method == "PATCH" -> Route.RenameTrack(id)
                seg[1] == "tracks" && seg.size == 3 && method == "DELETE" -> Route.DeleteTrack(id)
                else -> Route.NotFound
            }
        }
        return Route.NotFound
    }
}
