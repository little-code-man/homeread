package com.homeread.module.appupdate.controller;

import com.homeread.common.api.ApiResponse;
import com.homeread.module.appupdate.entity.AppRelease;
import com.homeread.module.appupdate.service.AppReleaseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "管理端-Android APK 版本发布")
@RestController
@RequestMapping("/api/admin/app/releases")
@RequiredArgsConstructor
public class AdminAppReleaseController {

    private final AppReleaseService appReleaseService;

    @Operation(summary = "上传发布新版 Android APK（自动清理旧版安装包释放空间）")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<AppRelease> publish(
            @RequestPart("file") MultipartFile file,
            @RequestParam int versionCode,
            @RequestParam String versionName,
            @RequestParam(required = false) String releaseNotes,
            @RequestParam(defaultValue = "false") boolean forceUpdate) {
        return ApiResponse.ok(appReleaseService.publishNewRelease(file, versionCode, versionName, releaseNotes, forceUpdate));
    }
}
