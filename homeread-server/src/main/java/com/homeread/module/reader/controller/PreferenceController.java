package com.homeread.module.reader.controller;

import com.homeread.common.api.ApiResponse;
import com.homeread.module.reader.entity.ReadingHistory;
import com.homeread.module.reader.service.ReaderSyncService;
import com.homeread.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "阅读端-阅读偏好与已读足迹")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PreferenceController {

    private final ReaderSyncService readerSyncService;

    @Operation(summary = "获取个人阅读排版与主题偏好 JSON")
    @GetMapping("/preferences")
    public ApiResponse<Map<String, String>> getPreferences() {
        String json = readerSyncService.getPreferenceJson(SecurityUtils.getCurrentUserId());
        return ApiResponse.ok(Map.of("configJson", json));
    }

    @Operation(summary = "保存个人阅读排版与主题偏好 JSON")
    @PutMapping("/preferences")
    public ApiResponse<Map<String, String>> savePreferences(@RequestBody PreferenceRequest request) {
        String saved = readerSyncService.savePreferenceJson(SecurityUtils.getCurrentUserId(), request.getConfigJson());
        return ApiResponse.ok(Map.of("configJson", saved));
    }

    @Operation(summary = "查看个人轻量已读足迹（物理删书后保留）")
    @GetMapping("/reading-history")
    public ApiResponse<List<ReadingHistory>> readingHistory() {
        return ApiResponse.ok(readerSyncService.listReadingHistory(SecurityUtils.getCurrentUserId()));
    }

    @Data
    public static class PreferenceRequest {
        private String configJson;
    }
}
