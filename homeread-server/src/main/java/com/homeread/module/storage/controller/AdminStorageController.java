package com.homeread.module.storage.controller;

import com.homeread.common.api.ApiResponse;
import com.homeread.module.storage.dto.StorageCleanupResponse;
import com.homeread.module.storage.dto.StorageOverviewResponse;
import com.homeread.module.storage.service.StorageLifecycleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "管理端-存储与空间回收")
@RestController
@RequestMapping("/api/admin/storage")
@RequiredArgsConstructor
public class AdminStorageController {

    private final StorageLifecycleService storageLifecycleService;

    @Operation(summary = "获取 ECS 磁盘与书库目录空间概览")
    @GetMapping("/overview")
    public ApiResponse<StorageOverviewResponse> overview() {
        return ApiResponse.ok(storageLifecycleService.getOverview());
    }

    @Operation(summary = "手动触发孤儿文件与临时目录空间回收")
    @PostMapping("/cleanup")
    public ApiResponse<StorageCleanupResponse> cleanup() {
        return ApiResponse.ok(storageLifecycleService.runFullCleanup(true));
    }
}
