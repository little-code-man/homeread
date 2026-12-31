package com.homeread.module.appupdate.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.homeread.common.api.ErrorCode;
import com.homeread.common.exception.BusinessException;
import com.homeread.module.appupdate.entity.AppRelease;
import com.homeread.module.appupdate.mapper.AppReleaseMapper;
import com.homeread.module.storage.service.StorageLifecycleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class AppReleaseService {

    private final AppReleaseMapper appReleaseMapper;
    private final StorageLifecycleService storageService;

    public AppRelease getLatest() {
        return appReleaseMapper.selectOne(
                new LambdaQueryWrapper<AppRelease>()
                        .orderByDesc(AppRelease::getVersionCode)
                        .last("LIMIT 1")
        );
    }

    public AppRelease requireById(Long id) {
        AppRelease release = appReleaseMapper.selectById(id);
        if (release == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "APK 版本不存在");
        }
        return release;
    }

    /**
     * 发布新版 Android APK：校验版本号递增 + 计算 SHA-256 + 事务提交后自动删除旧版 APK 释放 ECS 空间。
     */
    @Transactional(rollbackFor = Exception.class)
    public AppRelease publishNewRelease(
            MultipartFile apkFile,
            int versionCode,
            String versionName,
            String releaseNotes,
            boolean forceUpdate) {

        if (apkFile == null || apkFile.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "APK 文件不能为空");
        }
        String originalName = apkFile.getOriginalFilename() != null ? apkFile.getOriginalFilename() : "";
        if (!originalName.toLowerCase(Locale.ROOT).endsWith(".apk")) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持上传 .apk 安装包文件");
        }
        if (versionName == null || versionName.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "版本号名称不能为空");
        }

        AppRelease previous = getLatest();
        if (previous != null && versionCode <= previous.getVersionCode()) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "新版本 versionCode (" + versionCode + ") 必须大于当前线上版本 (" + previous.getVersionCode() + ")");
        }

        String safeFileName = "homeread-v" + versionCode + "-" + System.currentTimeMillis() + ".apk";
        Path targetPath;
        String sha256;
        long size;
        try {
            targetPath = storageService.prepareTargetPath("apks", "android", safeFileName);
            sha256 = saveAndComputeSha256(apkFile, targetPath);
            size = Files.size(targetPath);
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.STORAGE_ERROR, "保存 APK 文件失败", ex);
        }

        // 收集历史旧版 APK 路径，待发布成功后自动物理删除，避免旧安装包堆积占盘
        List<AppRelease> oldReleases = appReleaseMapper.selectList(null);
        List<String> oldApkPaths = oldReleases.stream()
                .map(AppRelease::getApkPath)
                .filter(p -> p != null && !p.isBlank())
                .toList();

        AppRelease release = new AppRelease();
        release.setVersionCode(versionCode);
        release.setVersionName(versionName.trim());
        release.setApkPath(storageService.toRelativeUnixPath(targetPath));
        release.setApkSize(size);
        release.setApkSha256(sha256);
        release.setReleaseNotes(releaseNotes);
        release.setForceUpdate(forceUpdate);
        appReleaseMapper.insert(release);

        if (!oldReleases.isEmpty()) {
            appReleaseMapper.delete(new LambdaQueryWrapper<AppRelease>().ne(AppRelease::getId, release.getId()));
            storageService.deleteFilesAfterCommit(oldApkPaths);
        }

        log.info("Published new Android release {} (code={}, size={} bytes)", versionName, versionCode, size);
        return release;
    }

    private String saveAndComputeSha256(MultipartFile file, Path target) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        try (InputStream raw = file.getInputStream();
             DigestInputStream dis = new DigestInputStream(raw, md);
             OutputStream out = Files.newOutputStream(target)) {
            dis.transferTo(out);
        }
        return HexFormat.of().formatHex(md.digest());
    }
}
