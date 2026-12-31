package com.homeread.module.convert.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.homeread.common.api.ErrorCode;
import com.homeread.common.enums.BookFormat;
import com.homeread.common.enums.BookStatus;
import com.homeread.common.enums.ConvertTaskStatus;
import com.homeread.common.exception.BusinessException;
import com.homeread.module.book.entity.Book;
import com.homeread.module.book.mapper.BookMapper;
import com.homeread.module.convert.engine.BookConverter;
import com.homeread.module.convert.engine.ConvertResult;
import com.homeread.module.convert.entity.ConvertTask;
import com.homeread.module.convert.mapper.ConvertTaskMapper;
import com.homeread.module.storage.service.StorageLifecycleService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;

/**
 * 单线程串行格式转换调度器（并发 = 1）：
 * - 启动时自动恢复上次异常中断的任务；
 * - 转换成功后原子落盘正式目录，并立即物理清理原始上传文件与临时目录（空间回收）；
 * - 若 PDF_TO_EPUB 转换成功，同时回收旧 PDF 原文件释放 ECS 磁盘空间。
 */
@Slf4j
@Service
public class ConvertTaskService implements ApplicationRunner {

    public static final String TYPE_INGEST = "INGEST_CONVERT";
    public static final String TYPE_PDF_TO_EPUB = "PDF_TO_EPUB";
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM");

    private final ConvertTaskMapper convertTaskMapper;
    private final BookMapper bookMapper;
    private final StorageLifecycleService storageService;
    private final List<BookConverter> converters;
    private final Executor convertTaskExecutor;

    public ConvertTaskService(
            ConvertTaskMapper convertTaskMapper,
            BookMapper bookMapper,
            StorageLifecycleService storageService,
            List<BookConverter> converters,
            @Qualifier("convertTaskExecutor") Executor convertTaskExecutor) {
        this.convertTaskMapper = convertTaskMapper;
        this.bookMapper = bookMapper;
        this.storageService = storageService;
        this.converters = converters;
        this.convertTaskExecutor = convertTaskExecutor;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<ConvertTask> unfinished = convertTaskMapper.selectList(
                new LambdaQueryWrapper<ConvertTask>()
                        .in(ConvertTask::getStatus, List.of(ConvertTaskStatus.PENDING, ConvertTaskStatus.RUNNING))
                        .orderByAsc(ConvertTask::getId)
        );
        if (unfinished.isEmpty()) {
            return;
        }
        log.info("Recovering {} unfinished convert task(s) on startup", unfinished.size());
        for (ConvertTask task : unfinished) {
            task.setStatus(ConvertTaskStatus.PENDING);
            convertTaskMapper.updateById(task);
            enqueueTask(task.getId());
        }
    }

    public void enqueueTask(Long taskId) {
        convertTaskExecutor.execute(() -> executeTask(taskId));
    }

    public void retryTask(Long taskId, String newChapterRegex) {
        ConvertTask task = convertTaskMapper.selectById(taskId);
        if (task == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "转换任务不存在");
        }
        if (task.getStatus() == ConvertTaskStatus.RUNNING || task.getStatus() == ConvertTaskStatus.PENDING) {
            throw new BusinessException(ErrorCode.CONFLICT, "该任务正在排队或执行中");
        }
        Path sourcePath = storageService.resolveSafe(task.getSourceTmpPath());
        if (!Files.isRegularFile(sourcePath)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "原始临时文件已被自动回收，请重新上传电子书");
        }

        task.setStatus(ConvertTaskStatus.PENDING);
        task.setErrorMessage(null);
        task.setRetryCount((task.getRetryCount() == null ? 0 : task.getRetryCount()) + 1);
        if (newChapterRegex != null && !newChapterRegex.isBlank()) {
            task.setChapterRegex(newChapterRegex.trim());
        }
        convertTaskMapper.updateById(task);

        if (TYPE_INGEST.equals(task.getTaskType())) {
            Book book = bookMapper.selectById(task.getBookId());
            if (book != null) {
                book.setStatus(BookStatus.PROCESSING);
                book.setErrorMessage(null);
                bookMapper.updateById(book);
            }
        }
        enqueueTask(taskId);
    }

    private void executeTask(Long taskId) {
        ConvertTask task = convertTaskMapper.selectById(taskId);
        if (task == null || task.getStatus() != ConvertTaskStatus.PENDING) {
            return;
        }
        Book book = bookMapper.selectById(task.getBookId());
        if (book == null) {
            task.setStatus(ConvertTaskStatus.FAILED);
            task.setErrorMessage("关联书籍已被删除");
            task.setFinishedAt(LocalDateTime.now());
            convertTaskMapper.updateById(task);
            return;
        }

        task.setStatus(ConvertTaskStatus.RUNNING);
        task.setStartedAt(LocalDateTime.now());
        task.setErrorMessage(null);
        convertTaskMapper.updateById(task);

        Path workDir = null;
        boolean succeeded = false;
        try {
            Path sourceFile = storageService.resolveSafe(task.getSourceTmpPath());
            if (!Files.isRegularFile(sourceFile)) {
                throw new IllegalStateException("待转换源文件不存在: " + task.getSourceTmpPath());
            }

            BookConverter converter = findConverter(task.getSourceFormat(), task.getTargetFormat());
            workDir = storageService.createTmpWorkDir("work-" + task.getId() + "-" + System.currentTimeMillis());

            ConvertResult result = converter.convert(sourceFile, workDir, task.getChapterRegex());

            String monthFolder = LocalDate.now().format(MONTH_FMT);
            String targetExt = result.getTargetFormat().name().toLowerCase(Locale.ROOT);
            Path finalBookPath = storageService.prepareTargetPath("books", monthFolder, book.getBookUuid() + "." + targetExt);
            Files.move(result.getOutputBookFile(), finalBookPath, StandardCopyOption.REPLACE_EXISTING);

            String newCoverRel = book.getCoverPath();
            String oldCoverToDelete = null;
            if (result.getOutputCoverFile() != null && Files.isRegularFile(result.getOutputCoverFile())) {
                Path finalCoverPath = storageService.prepareTargetPath("covers", monthFolder, book.getBookUuid() + ".jpg");
                Files.move(result.getOutputCoverFile(), finalCoverPath, StandardCopyOption.REPLACE_EXISTING);
                String candidateRel = storageService.toRelativeUnixPath(finalCoverPath);
                if (newCoverRel != null && !newCoverRel.equals(candidateRel)) {
                    oldCoverToDelete = newCoverRel;
                }
                newCoverRel = candidateRel;
            }

            String oldBookFileToDelete = null;
            String newBookRel = storageService.toRelativeUnixPath(finalBookPath);
            if (book.getFilePath() != null && !book.getFilePath().equals(newBookRel)) {
                oldBookFileToDelete = book.getFilePath();
            }

            // 更新书籍元数据（若解析到有效书名则覆盖默认文件名，保留管理员已填写的有效信息）
            if (TYPE_INGEST.equals(task.getTaskType())) {
                if (result.getTitle() != null && !result.getTitle().isBlank()) {
                    book.setTitle(truncate(result.getTitle(), 250));
                }
                if (result.getAuthor() != null && !result.getAuthor().isBlank()) {
                    book.setAuthor(truncate(result.getAuthor(), 250));
                }
                if (result.getDescription() != null && !result.getDescription().isBlank()) {
                    book.setDescription(result.getDescription());
                }
                if (result.getLanguage() != null && !result.getLanguage().isBlank()) {
                    book.setLanguage(truncate(result.getLanguage(), 30));
                }
            }

            book.setTargetFormat(result.getTargetFormat());
            book.setFilePath(newBookRel);
            book.setFileSize(Files.size(finalBookPath));
            book.setCoverPath(newCoverRel);
            book.setPageCount(result.getPageCount());
            book.setWordCount(result.getWordCount());
            book.setStatus(BookStatus.READY);
            book.setErrorMessage(null);
            bookMapper.updateById(book);

            task.setStatus(ConvertTaskStatus.SUCCESS);
            task.setFinishedAt(LocalDateTime.now());
            convertTaskMapper.updateById(task);
            succeeded = true;

            // 空间回收 1：如为 PDF_TO_EPUB 或换封面，回收旧物理文件
            List<String> obsoleteFiles = new ArrayList<>();
            if (oldBookFileToDelete != null) obsoleteFiles.add(oldBookFileToDelete);
            if (oldCoverToDelete != null) obsoleteFiles.add(oldCoverToDelete);
            for (String rel : obsoleteFiles) {
                storageService.deleteRelativeFileQuietly(rel);
            }

            // 空间回收 2：转码成功后立即删除原始上传文件与上传暂存目录（INGEST_CONVERT 彻底零双倍占用）
            if (TYPE_INGEST.equals(task.getTaskType())) {
                Path sourceParent = sourceFile.getParent();
                if (sourceParent != null && sourceParent.startsWith(storageService.getRootPath().resolve("tmp"))) {
                    storageService.deleteDirectoryQuietly(sourceParent);
                } else {
                    storageService.deleteRelativeFileQuietly(task.getSourceTmpPath());
                }
            }
            log.info("Convert task {} succeeded for book {}: {} -> {} ({} bytes)",
                    taskId, book.getId(), task.getSourceFormat(), result.getTargetFormat(), book.getFileSize());
        } catch (Exception ex) {
            String errMsg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            log.error("Convert task {} failed for book {}: {}", taskId, book.getId(), errMsg, ex);

            task.setStatus(ConvertTaskStatus.FAILED);
            task.setErrorMessage(truncate(errMsg, 950));
            task.setFinishedAt(LocalDateTime.now());
            convertTaskMapper.updateById(task);

            // 仅首次入库转换失败时将书籍标为 FAILED；若是已有 READY PDF 转 EPUB 失败，保持原 PDF 完好可读！
            if (TYPE_INGEST.equals(task.getTaskType())) {
                book.setStatus(BookStatus.FAILED);
                book.setErrorMessage(truncate(errMsg, 500));
                bookMapper.updateById(book);
            }
        } finally {
            // 无论成功或失败，立即清理本次转换的临时工作目录
            if (workDir != null) {
                storageService.deleteDirectoryQuietly(workDir);
            }
            if (succeeded) {
                log.debug("Cleaned temporary workspace for succeeded task {}", taskId);
            }
        }
    }

    private BookConverter findConverter(BookFormat source, BookFormat target) {
        return converters.stream()
                .filter(c -> c.supports(source, target))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("找不到匹配的转换器: " + source + " -> " + target));
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
