package com.homeread.module.appupdate.controller;

import com.homeread.common.api.ApiResponse;
import com.homeread.module.appupdate.entity.AppRelease;
import com.homeread.module.appupdate.service.AppReleaseService;
import com.homeread.module.storage.service.FileDownloadHelper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@Tag(name = "Android App 应用内自更新")
@RestController
@RequestMapping("/api/app")
@RequiredArgsConstructor
public class AppReleaseController {

    private final AppReleaseService appReleaseService;
    private final FileDownloadHelper fileDownloadHelper;

    @Operation(summary = "获取最新发布的 Android App 版本信息")
    @GetMapping("/latest")
    public ApiResponse<AppRelease> latest() {
        return ApiResponse.ok(appReleaseService.getLatest());
    }

    @Operation(summary = "下载指定版本的 Android APK（支持断点续传）")
    @GetMapping("/releases/{id}/download")
    public ResponseEntity<StreamingResponseBody> downloadApk(@PathVariable Long id, @RequestHeader HttpHeaders requestHeaders) {
        AppRelease release = appReleaseService.requireById(id);
        return fileDownloadHelper.buildDownloadResponse(
                release.getApkPath(),
                "HomeRead-v" + release.getVersionName() + ".apk",
                MediaType.parseMediaType("application/vnd.android.package-archive"),
                false,
                requestHeaders
        );
    }
}
