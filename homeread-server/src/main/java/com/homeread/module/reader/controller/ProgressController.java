package com.homeread.module.reader.controller;

import com.homeread.common.api.ApiResponse;
import com.homeread.module.reader.dto.SyncProgressRequest;
import com.homeread.module.reader.entity.ReadingProgress;
import com.homeread.module.reader.service.ReaderSyncService;
import com.homeread.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "阅读端-跨设备进度同步")
@RestController
@RequestMapping("/api/progress")
@RequiredArgsConstructor
public class ProgressController {

    private final ReaderSyncService readerSyncService;

    @Operation(summary = "查询当前用户某本书的最新阅读进度")
    @GetMapping("/{bookId}")
    public ApiResponse<ReadingProgress> getProgress(@PathVariable Long bookId) {
        return ApiResponse.ok(readerSyncService.getProgress(SecurityUtils.getCurrentUserId(), bookId));
    }

    @Operation(summary = "上报最新阅读进度（同步联动更新书架最近阅读时间）")
    @PutMapping("/{bookId}")
    public ApiResponse<ReadingProgress> syncProgress(
            @PathVariable Long bookId,
            @Valid @RequestBody SyncProgressRequest request) {
        return ApiResponse.ok(readerSyncService.syncProgress(SecurityUtils.getCurrentUserId(), bookId, request));
    }
}
