package com.homeread.module.reader.controller;

import com.homeread.common.api.ApiResponse;
import com.homeread.module.reader.dto.CreateBookmarkRequest;
import com.homeread.module.reader.entity.Bookmark;
import com.homeread.module.reader.service.ReaderSyncService;
import com.homeread.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "阅读端-个人书签")
@RestController
@RequestMapping("/api/bookmarks")
@RequiredArgsConstructor
public class BookmarkController {

    private final ReaderSyncService readerSyncService;

    @Operation(summary = "查询某本书的个人书签列表")
    @GetMapping
    public ApiResponse<List<Bookmark>> listByBook(@RequestParam Long bookId) {
        return ApiResponse.ok(readerSyncService.listBookmarks(SecurityUtils.getCurrentUserId(), bookId));
    }

    @Operation(summary = "添加个人书签")
    @PostMapping
    public ApiResponse<Bookmark> create(@Valid @RequestBody CreateBookmarkRequest request) {
        return ApiResponse.ok(readerSyncService.createBookmark(SecurityUtils.getCurrentUserId(), request));
    }

    @Operation(summary = "删除个人书签")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        readerSyncService.deleteBookmark(SecurityUtils.getCurrentUserId(), id);
        return ApiResponse.ok();
    }
}
