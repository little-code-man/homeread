package com.homeread.module.reader.controller;

import com.homeread.common.api.ApiResponse;
import com.homeread.common.enums.ShelfStatus;
import com.homeread.module.reader.dto.ShelfItemResponse;
import com.homeread.module.reader.dto.ShelfUpsertRequest;
import com.homeread.module.reader.entity.UserShelf;
import com.homeread.module.reader.service.ReaderSyncService;
import com.homeread.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "阅读端-个人书架与缓存同步")
@RestController
@RequestMapping("/api/shelf")
@RequiredArgsConstructor
public class ShelfController {

    private final ReaderSyncService readerSyncService;

    @Operation(summary = "获取当前用户的个人书架（含书籍信息与阅读进度）")
    @GetMapping
    public ApiResponse<List<ShelfItemResponse>> myShelf(@RequestParam(required = false) ShelfStatus status) {
        return ApiResponse.ok(readerSyncService.listUserShelf(SecurityUtils.getCurrentUserId(), status));
    }

    @Operation(summary = "加入书架 / 切换阅读状态（在读/想读/已读）/ 置顶")
    @PutMapping("/{bookId}")
    public ApiResponse<UserShelf> upsert(@PathVariable Long bookId, @RequestBody ShelfUpsertRequest request) {
        return ApiResponse.ok(readerSyncService.upsertShelf(SecurityUtils.getCurrentUserId(), bookId, request));
    }

    @Operation(summary = "移出个人书架")
    @DeleteMapping("/{bookId}")
    public ApiResponse<Void> remove(@PathVariable Long bookId) {
        readerSyncService.removeFromShelf(SecurityUtils.getCurrentUserId(), bookId);
        return ApiResponse.ok();
    }

    @Operation(summary = "检测手机本地已缓存书籍中哪些已在云端下架（用于联动回收手机缓存）")
    @PostMapping("/sync-check")
    public ApiResponse<Map<String, List<Long>>> syncCheck(@RequestBody List<Long> cachedBookIds) {
        return ApiResponse.ok(Map.of("deletedBookIds", readerSyncService.findDeletedBookIds(cachedBookIds)));
    }
}
