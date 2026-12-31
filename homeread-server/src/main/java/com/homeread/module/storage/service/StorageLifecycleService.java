package com.homeread.module.storage.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.homeread.common.api.ErrorCode;
import com.homeread.common.enums.ConvertTaskStatus;
import com.homeread.common.exception.BusinessException;
import com.homeread.config.HomeReadProperties;
import com.homeread.module.appupdate.entity.AppRelease;
import com.homeread.module.appupdate.mapper.AppReleaseMapper;
import com.homeread.module.book.entity.Book;
import com.homeread.module.book.mapper.BookMapper;
import com.homeread.module.convert.entity.ConvertTask;
import com.homeread.module.convert.mapper.ConvertTaskMapper;
import com.homeread.module.storage.dto.StorageCleanupResponse;
import com.homeread.module.storage.dto.StorageOverviewResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

/**
 * 全链路存储生命周期与空间回收服务。
 * 职责：安全路径解析、转码临时目录清理、事务提交后物理删盘、孤儿文件巡检回收与 ECS 磁盘水位监控。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StorageLifecycleService {

    private final HomeReadProperties properties;
    private final BookMapper bookMapper;
    private final ConvertTaskMapper convertTaskMapper;
    private final AppReleaseMapper appReleaseMapper;

    public Path getRootPath() {
        return Path.of(properties.getStorage().getRootDir()).toAbsolutePath().normalize();
    }

    public Path resolveSafe(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new BusinessException(ErrorCode.STORAGE_ERROR, "存储路径不能为空");
        }
        Path root = getRootPath();
        Path resolved = root.resolve(relativePath).normalize();
        if (!resolved.startsWith(root)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "非法的文件路径访问");
        }
        return resolved;
    }

    public String toRelativeUnixPath(Path absolutePath) {
        Path root = getRootPath();
        Path normalized = absolutePath.toAbsolutePath().normalize();
        if (!normalized.startsWith(root)) {
            throw new BusinessException(ErrorCode.STORAGE_ERROR, "目标路径不在存储根目录下");
        }
        return root.relativize(normalized).toString().replace('\\', '/');
    }

    public Path createTmpWorkDir(String dirName) throws IOException {
        Path dir = resolveSafe("tmp/" + dirName);
        Files.createDirectories(dir);
        return dir;
    }

    public Path prepareTargetPath(String bucket, String subFolder, String fileName) throws IOException {
        Path target = resolveSafe(bucket + "/" + subFolder + "/" + fileName);
        Files.createDirectories(target.getParent());
        return target;
    }

    /**
     * 在当前数据库事务提交成功后物理删除磁盘文件，避免事务回滚造成文件误删。
     */
    public void deleteFilesAfterCommit(Collection<String> relativePaths) {
        List<String> validPaths = relativePaths.stream()
                .filter(p -> p != null && !p.isBlank())
                .distinct()
                .toList();
        if (validPaths.isEmpty()) {
            return;
        }
        Runnable deleteAction = () -> {
            for (String rel : validPaths) {
                deleteRelativeFileQuietly(rel);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deleteAction.run();
                }
            });
        } else {
            deleteAction.run();
        }
    }

    public long deleteRelativeFileQuietly(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return 0L;
        }
        try {
            Path path = resolveSafe(relativePath);
            if (Files.isRegularFile(path)) {
                long size = Files.size(path);
                Files.deleteIfExists(path);
                log.info("Deleted physical file: {} ({} bytes)", relativePath, size);
                return size;
            }
        } catch (Exception ex) {
            log.warn("Failed to delete file {}: {}", relativePath, ex.getMessage());
        }
        return 0L;
    }

    public long deleteDirectoryQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return 0L;
        }
        Path root = getRootPath();
        Path normalized = dir.toAbsolutePath().normalize();
        if (!normalized.startsWith(root) || normalized.equals(root)) {
            log.warn("Refused unsafe directory deletion: {}", normalized);
            return 0L;
        }
        AtomicLong freed = new AtomicLong(0L);
        try (Stream<Path> walk = Files.walk(normalized)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    if (Files.isRegularFile(p)) {
                        freed.addAndGet(Files.size(p));
                    }
                    Files.deleteIfExists(p);
                } catch (IOException ex) {
                    log.warn("Failed to delete path {}: {}", p, ex.getMessage());
                }
            });
        } catch (IOException ex) {
            log.warn("Failed to walk directory for deletion {}: {}", normalized, ex.getMessage());
        }
        return freed.get();
    }

    public StorageOverviewResponse getOverview() {
        Path root = getRootPath();
        try {
            Files.createDirectories(root);
            FileStore store = Files.getFileStore(root);
            long total = store.getTotalSpace();
            long usable = store.getUsableSpace();
            long used = Math.max(0, total - usable);
            double percent = total > 0 ? Math.round((used * 10000.0) / total) / 100.0 : 0.0;

            return StorageOverviewResponse.builder()
                    .diskTotalBytes(total)
                    .diskUsableBytes(usable)
                    .diskUsedBytes(used)
                    .diskUsagePercent(percent)
                    .warning(percent >= properties.getStorage().getDiskWarnThresholdPercent())
                    .booksDirBytes(calculateDirSize(root.resolve("books")))
                    .coversDirBytes(calculateDirSize(root.resolve("covers")))
                    .apksDirBytes(calculateDirSize(root.resolve("apks")))
                    .tmpDirBytes(calculateDirSize(root.resolve("tmp")))
                    .build();
        } catch (IOException ex) {
            log.error("Failed to inspect storage disk overview", ex);
            return StorageOverviewResponse.builder().build();
        }
    }

    /**
     * 每日凌晨 03:00 自动巡检清理超时临时目录与孤儿文件。
     */
    @Scheduled(cron = "0 0 3 * * ?")
    public void scheduledCleanup() {
        StorageCleanupResponse report = runFullCleanup(false);
        log.info("Scheduled storage cleanup finished: tmpDirs={}, orphanFiles={}, reclaimed={} bytes",
                report.getDeletedTmpDirs(), report.getDeletedOrphanFiles(), report.getReclaimedBytes());
    }

    /**
     * 执行全量存储巡检回收。
     *
     * @param forceCleanAllInactiveTmp 手动点击清理时，是否立即清理非活跃任务的全部 tmp 目录（不等待 24 小时）
     */
    public StorageCleanupResponse runFullCleanup(boolean forceCleanAllInactiveTmp) {
        Path root = getRootPath();
        AtomicInteger deletedTmpDirs = new AtomicInteger(0);
        AtomicInteger deletedOrphanFiles = new AtomicInteger(0);
        AtomicLong reclaimedBytes = new AtomicLong(0L);

        // 1. 收集当前活跃任务（PENDING / RUNNING）正在使用的 tmp 目录，绝对不误删
        Set<Path> activeTmpDirs = new HashSet<>();
        List<ConvertTask> activeTasks = convertTaskMapper.selectList(
                new LambdaQueryWrapper<ConvertTask>()
                        .in(ConvertTask::getStatus, List.of(ConvertTaskStatus.PENDING, ConvertTaskStatus.RUNNING))
        );
        for (ConvertTask task : activeTasks) {
            if (task.getSourceTmpPath() != null && !task.getSourceTmpPath().isBlank()) {
                try {
                    Path p = resolveSafe(task.getSourceTmpPath());
                    if (p.getParent() != null) {
                        activeTmpDirs.add(p.getParent());
                    }
                } catch (Exception ignored) {
                }
            }
        }

        // 2. 清理 tmp/ 下超时或非活跃临时目录
        Path tmpRoot = root.resolve("tmp");
        if (Files.isDirectory(tmpRoot)) {
            Instant cutoff = Instant.now().minus(properties.getStorage().getTmpRetentionHours(), ChronoUnit.HOURS);
            try (Stream<Path> children = Files.list(tmpRoot)) {
                for (Path child : children.toList()) {
                    if (activeTmpDirs.contains(child.toAbsolutePath().normalize())) {
                        continue;
                    }
                    try {
                        Instant modified = Files.getLastModifiedTime(child).toInstant();
                        if (forceCleanAllInactiveTmp || modified.isBefore(cutoff)) {
                            long freed = Files.isDirectory(child)
                                    ? deleteDirectoryQuietly(child)
                                    : deleteFileDirectly(child);
                            reclaimedBytes.addAndGet(freed);
                            deletedTmpDirs.incrementAndGet();
                        }
                    } catch (IOException ex) {
                        log.warn("Failed checking tmp entry {}: {}", child, ex.getMessage());
                    }
                }
            } catch (IOException ex) {
                log.warn("Failed listing tmp root {}", tmpRoot, ex);
            }
        }

        // 3. 收集数据库中全部有效引用的文件路径
        Set<String> referencedPaths = new HashSet<>();
        for (Book book : bookMapper.selectList(null)) {
            if (book.getFilePath() != null && !book.getFilePath().isBlank()) {
                referencedPaths.add(book.getFilePath().replace('\\', '/'));
            }
            if (book.getCoverPath() != null && !book.getCoverPath().isBlank()) {
                referencedPaths.add(book.getCoverPath().replace('\\', '/'));
            }
        }
        for (AppRelease release : appReleaseMapper.selectList(null)) {
            if (release.getApkPath() != null && !release.getApkPath().isBlank()) {
                referencedPaths.add(release.getApkPath().replace('\\', '/'));
            }
        }

        // 4. 扫描 books / covers / apks 中的无引用孤儿文件并彻底回收
        for (String bucket : List.of("books", "covers", "apks")) {
            Path bucketDir = root.resolve(bucket);
            if (!Files.isDirectory(bucketDir)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(bucketDir)) {
                List<Path> files = walk.filter(Files::isRegularFile).toList();
                for (Path file : files) {
                    String rel = toRelativeUnixPath(file);
                    if (!referencedPaths.contains(rel)) {
                        long freed = deleteFileDirectly(file);
                        reclaimedBytes.addAndGet(freed);
                        deletedOrphanFiles.incrementAndGet();
                        log.info("Reclaimed orphan file: {} ({} bytes)", rel, freed);
                    }
                }
            } catch (IOException ex) {
                log.warn("Failed scanning bucket {} for orphans", bucket, ex);
            }
            pruneEmptyDirs(bucketDir);
        }

        return StorageCleanupResponse.builder()
                .deletedTmpDirs(deletedTmpDirs.get())
                .deletedOrphanFiles(deletedOrphanFiles.get())
                .reclaimedBytes(reclaimedBytes.get())
                .build();
    }

    private long deleteFileDirectly(Path file) {
        try {
            long size = Files.size(file);
            Files.deleteIfExists(file);
            return size;
        } catch (IOException ex) {
            log.warn("Failed deleting file {}: {}", file, ex.getMessage());
            return 0L;
        }
    }

    private void pruneEmptyDirs(Path bucketRoot) {
        try (Stream<Path> walk = Files.walk(bucketRoot)) {
            walk.filter(Files::isDirectory)
                    .filter(p -> !p.equals(bucketRoot))
                    .sorted(Comparator.reverseOrder())
                    .forEach(dir -> {
                        try (Stream<Path> entries = Files.list(dir)) {
                            if (entries.findAny().isEmpty()) {
                                Files.deleteIfExists(dir);
                            }
                        } catch (IOException ignored) {
                        }
                    });
        } catch (IOException ignored) {
        }
    }

    private long calculateDirSize(Path dir) {
        if (!Files.exists(dir)) {
            return 0L;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile)
                    .mapToLong(p -> {
                        try {
                            return Files.size(p);
                        } catch (IOException e) {
                            return 0L;
                        }
                    })
                    .sum();
        } catch (IOException ex) {
            log.warn("Failed to calculate directory size for {}", dir, ex);
            return 0L;
        }
    }
}
