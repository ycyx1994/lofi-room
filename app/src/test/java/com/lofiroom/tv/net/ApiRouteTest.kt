package com.lofiroom.tv.net

import org.junit.Assert.assertEquals
import org.junit.Test

/** LanServer 路由分类纯逻辑（REVIEW-2026-12-14 #9）：(path, method) → Route 矩阵 */
class ApiRouteTest {

    private fun r(path: String, method: String) = ApiRoute.classify(path, method)

    @Test
    fun index_only_for_empty_path_get() {
        assertEquals(ApiRoute.Route.Index, r("", "GET"))
        assertEquals(ApiRoute.Route.NotFound, r("", "POST"))
        assertEquals(ApiRoute.Route.NotFound, r("index.html", "GET"))
    }

    @Test
    fun flat_api_routes() {
        assertEquals(ApiRoute.Route.State, r("api/state", "GET"))
        assertEquals(ApiRoute.Route.Export, r("api/export", "GET"))
        assertEquals(ApiRoute.Route.Import, r("api/import", "POST"))
        assertEquals(ApiRoute.Route.Wallpapers, r("api/wallpapers", "GET"))
        assertEquals(ApiRoute.Route.UploadWall, r("api/wallpapers", "POST"))
        assertEquals(ApiRoute.Route.Tracks, r("api/tracks", "GET"))
        assertEquals(ApiRoute.Route.UploadTrack, r("api/tracks", "POST"))
        // 方法不对不落面：GET api/import / POST api/state → 404
        assertEquals(ApiRoute.Route.NotFound, r("api/import", "GET"))
        assertEquals(ApiRoute.Route.NotFound, r("api/state", "POST"))
    }

    @Test
    fun thumbs_route_and_bad_id() {
        assertEquals(ApiRoute.Route.Thumb(3), r("api/thumbs/wall/3", "GET"))
        assertEquals(ApiRoute.Route.BadId, r("api/thumbs/wall/x", "GET")) // 非数字 id → 400
        // 非 GET 不落 thumbs 分支，按段解析 seg[2]="wall" 非数字 → 400（历史语义）
        assertEquals(ApiRoute.Route.BadId, r("api/thumbs/wall/3", "POST"))
    }

    @Test
    fun item_routes_by_method_and_suffix() {
        assertEquals(ApiRoute.Route.ApplyWall(2), r("api/wallpapers/2/apply", "POST"))
        assertEquals(ApiRoute.Route.DeleteWall(2), r("api/wallpapers/2", "DELETE"))
        assertEquals(ApiRoute.Route.PlayTrack(7), r("api/tracks/7/play", "POST"))
        assertEquals(ApiRoute.Route.MoveTrack(7), r("api/tracks/7/move", "POST"))
        assertEquals(ApiRoute.Route.RenameTrack(7), r("api/tracks/7", "PATCH"))
        assertEquals(ApiRoute.Route.DeleteTrack(7), r("api/tracks/7", "DELETE"))
        // 方法/后缀不匹配 → 404
        assertEquals(ApiRoute.Route.NotFound, r("api/wallpapers/2/apply", "GET"))
        assertEquals(ApiRoute.Route.NotFound, r("api/wallpapers/2", "GET"))
        assertEquals(ApiRoute.Route.NotFound, r("api/tracks/7/play", "DELETE"))
    }

    @Test
    fun bad_id_wins_over_not_found_inside_api() {
        // 历史语义：api/{任意}/{非数字} 一律 400（id 先解析、后匹配分支）
        assertEquals(ApiRoute.Route.BadId, r("api/whatever/nope", "GET"))
        assertEquals(ApiRoute.Route.BadId, r("api/state/", "GET")) // 尾斜杠 ≠ api/state
        // 非 api 前缀不受影响
        assertEquals(ApiRoute.Route.NotFound, r("whatever/nope", "GET"))
    }

    @Test
    fun thumb_index_out_of_range_still_classifies() {
        // 越界是分发层的业务判断（bad("id 越界")），分类层只管解析
        assertEquals(ApiRoute.Route.ApplyWall(999), r("api/wallpapers/999/apply", "POST"))
        assertEquals(ApiRoute.Route.Thumb(-1), r("api/thumbs/wall/-1", "GET"))
    }
}
