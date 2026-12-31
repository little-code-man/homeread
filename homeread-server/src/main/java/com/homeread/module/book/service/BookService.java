package com.homeread.module.book.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.homeread.common.api.ErrorCode;
import com.homeread.common.enums.*;
import com.homeread.common.exception.BusinessException;
import com.homeread.module.book.dto.BookDeleteCheckResponse;
import com.homeread.module.book.dto.BookDetailResponse;
import com.homeread.module.book.dto.BookUploadResponse;
import com.homeread.module.book.dto.UpdateBookRequest;
import com.homeread.module.book.entity.Book;
import com.homeread.module.book.entity.Category;
import com.homeread.module.book.mapper.BookMapper;
import com.homeread.module.book.mapper.CategoryMapper;
import com.homeread.module.convert.entity.ConvertTask;
import com.homeread.module.convert.mapper.ConvertTaskMapper;
import com.homeread.module.convert.service.ConvertTaskService;
import com.homeread.module.reader.entity.Bookmark;
import com.homeread.module.reader.entity.ReadingHistory;
import com.homeread.module.reader.entity.ReadingProgress;
import com.homeread.module.reader.entity.UserShelf;
import com.homeread.module.reader.mapper.BookmarkMapper;
import com.homeread.module.reader.mapper.ReadingHistoryMapper;
import com.homeread.module.reader.mapper.ReadingProgressMapper;
import com.homeread.module.reader.mapper.UserShelfMapper;
import com.homeread.module.storage.service.CoverImageHelper;
import com.homeread.module.storage.service.StorageLifecycleService;
import com.homeread.module.user.entity.SysUser;
import com.homeread.module.user.mapper.SysUserMapper;
import com.homeread.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookService {

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM");

    private final BookMapper bookMapper;
    private final CategoryMapper categoryMapper;
    private final ConvertTaskMapper convertTaskMapper;
    private final ConvertTaskService convertTaskService;
    private final StorageLifecycleService storageService;
    private final CoverImageHelper coverImageHelper;
    private final UserShelfMapper userShelfMapper;
    private final ReadingProgressMapper readingProgressMapper;
    private final BookmarkMapper bookmarkMapper;
    private final ReadingHistoryMapper readingHistoryMapper;
    private final SysUserMapper sysUserMapper;

    /**
     * 管理员上传电子书：流式落盘 tmp + 单遍计算 SHA-256 判重 + 入单线程串行转码队列。
     */
    @Transactional(rollbackFor = Exception.class)
    public BookUploadResponse uploadBook(
            MultipartFile file,
            BookVisibility visibility,
            Long categoryId,
            String chapterRegex,
            Long uploaderId) {

        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "上传文件不能为空");
        }
        String originalName = Optional.ofNullable(file.getOriginalFilename()).orElse("unknown");
        String ext = extractExtension(originalName);
        BookFormat sourceFormat = BookFormat.fromExtension(ext)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNSUPPORTED_FORMAT,
                        "不支持的文件格式: ." + ext + "（当前支持 PDF/EPUB/MOBI/AZW3/TXT）"));

        String bookUuid = UUID.randomUUID().toString();
        Path uploadDir = null;
        String sha256;
        Path savedTmpFile;
        try {
            uploadDir = storageService.createTmpWorkDir("upload-" + bookUuid);
            // 使用安全文件名落盘，彻底杜绝路径穿越
            String safeBaseTitle = stripExtension(Path.of(originalName).getFileName().toString());
            savedTmpFile = uploadDir.resolve(sanitizeFileName(safeBaseTitle) + "." + ext.toLowerCase(Locale.ROOT));
            sha256 = saveAndComputeSha256(file, savedTmpFile);
        } catch (IOException ex) {
            if (uploadDir != null) {
                storageService.deleteDirectoryQuietly(uploadDir);
            }
            throw new BusinessException(ErrorCode.STORAGE_ERROR, "写入临时上传文件失败", ex);
        }

        // SHA-256 重复检测（仅与非失败状态的书判重）
        Book duplicate = bookMapper.selectOne(
                new LambdaQueryWrapper<Book>()
                        .eq(Book::getFileSha256, sha256)
                        .ne(Book::getStatus, BookStatus.FAILED)
                        .last("LIMIT 1")
        );
        if (duplicate != null) {
            storageService.deleteDirectoryQuietly(uploadDir);
            throw new BusinessException(ErrorCode.DUPLICATE_BOOK,
                    "书库中已存在相同电子书：《" + duplicate.getTitle() + "》");
        }

        BookFormat targetFormat = (sourceFormat == BookFormat.PDF) ? BookFormat.PDF : BookFormat.EPUB;
        String defaultTitle = stripExtension(Path.of(originalName).getFileName().toString());
        if (defaultTitle.isBlank()) {
            defaultTitle = "未命名电子书";
        }

        Book book = new Book();
        book.setBookUuid(bookUuid);
        book.setTitle(defaultTitle.length() > 250 ? defaultTitle.substring(0, 250) : defaultTitle);
        book.setAuthor("");
        book.setLanguage("zh-CN");
        book.setCategoryId(categoryId);
        book.setTags("");
        book.setOriginalFormat(sourceFormat);
        book.setTargetFormat(targetFormat);
        book.setFileSize(file.getSize());
        book.setFileSha256(sha256);
        book.setPageCount(0);
        book.setWordCount(0);
        book.setVisibility(visibility != null ? visibility : BookVisibility.FAMILY);
        book.setStatus(BookStatus.PROCESSING);
        book.setUploaderId(uploaderId);
        bookMapper.insert(book);

        ConvertTask task = new ConvertTask();
        task.setBookId(book.getId());
        task.setTaskType(ConvertTaskService.TYPE_INGEST);
        task.setSourceFormat(sourceFormat);
        task.setSourceTmpPath(storageService.toRelativeUnixPath(savedTmpFile));
        task.setTargetFormat(targetFormat);
        task.setChapterRegex(chapterRegex != null && !chapterRegex.isBlank() ? chapterRegex.trim() : null);
        task.setStatus(ConvertTaskStatus.PENDING);
        task.setRetryCount(0);
        convertTaskMapper.insert(task);

        Long taskId = task.getId();
        runAfterCommit(() -> convertTaskService.enqueueTask(taskId));

        return BookUploadResponse.builder()
                .bookId(book.getId())
                .taskId(taskId)
                .title(book.getTitle())
                .originalFormat(sourceFormat)
                .targetFormat(targetFormat)
                .status(book.getStatus())
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public Book updateBook(Long bookId, UpdateBookRequest req) {
        Book book = requireBook(bookId);
        book.setTitle(req.getTitle().trim());
        book.setAuthor(req.getAuthor() != null ? req.getAuthor().trim() : "");
        book.setDescription(req.getDescription());
        book.setCategoryId(req.getCategoryId());
        book.setTags(req.getTags() != null ? req.getTags().trim() : "");
        if (req.getVisibility() != null) {
            book.setVisibility(req.getVisibility());
        }
        bookMapper.updateById(book);
        return book;
    }

    @Transactional(rollbackFor = Exception.class)
    public Book updateCover(Long bookId, MultipartFile coverFile) {
        if (coverFile == null || coverFile.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "封面图片不能为空");
        }
        Book book = requireBook(bookId);
        String oldCover = book.getCoverPath();
        String monthFolder = LocalDate.now().format(MONTH_FMT);
        String fileName = book.getBookUuid() + "-" + System.currentTimeMillis() + ".jpg";
        try {
            Path target = storageService.prepareTargetPath("covers", monthFolder, fileName);
            try (InputStream in = coverFile.getInputStream()) {
                coverImageHelper.compressToCover(in, target);
            }
            book.setCoverPath(storageService.toRelativeUnixPath(target));
            bookMapper.updateById(book);
            if (oldCover != null && !oldCover.isBlank()) {
                storageService.deleteFilesAfterCommit(List.of(oldCover));
            }
            return book;
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.STORAGE_ERROR, "处理封面图片失败: " + ex.getMessage(), ex);
        }
    }

    /**
     * 管理员对已上架的纯文字 PDF 手动触发重排转标准 EPUB。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long triggerPdfToEpub(Long bookId) {
        Book book = requireBook(bookId);
        if (book.getStatus() != BookStatus.READY) {
            throw new BusinessException(ErrorCode.BOOK_NOT_READY, "书籍尚未就绪，暂不能发起转换");
        }
        if (book.getTargetFormat() != BookFormat.PDF || book.getFilePath() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅当前为 PDF 格式的书籍支持转为 EPUB");
        }
        long activeCount = convertTaskMapper.selectCount(
                new LambdaQueryWrapper<ConvertTask>()
                        .eq(ConvertTask::getBookId, bookId)
                        .in(ConvertTask::getStatus, List.of(ConvertTaskStatus.PENDING, ConvertTaskStatus.RUNNING))
        );
        if (activeCount > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该书已有进行中的转换任务，请勿重复提交");
        }

        ConvertTask task = new ConvertTask();
        task.setBookId(bookId);
        task.setTaskType(ConvertTaskService.TYPE_PDF_TO_EPUB);
        task.setSourceFormat(BookFormat.PDF);
        task.setSourceTmpPath(book.getFilePath());
        task.setTargetFormat(BookFormat.EPUB);
        task.setStatus(ConvertTaskStatus.PENDING);
        task.setRetryCount(0);
        convertTaskMapper.insert(task);

        Long taskId = task.getId();
        runAfterCommit(() -> convertTaskService.enqueueTask(taskId));
        return taskId;
    }

    /**
     * 删书前防误删检测：检查是否有家庭成员当前处于「在读」状态并返回进度。
     */
    public BookDeleteCheckResponse checkBeforeDelete(Long bookId) {
        Book book = requireBook(bookId);

        List<UserShelf> activeShelves = userShelfMapper.selectList(
                new LambdaQueryWrapper<UserShelf>()
                        .eq(UserShelf::getBookId, bookId)
                        .eq(UserShelf::getShelfStatus, ShelfStatus.READING)
        );
        if (activeShelves.isEmpty()) {
            return BookDeleteCheckResponse.builder()
                    .bookId(book.getId())
                    .title(book.getTitle())
                    .fileSize(Optional.ofNullable(book.getFileSize()).orElse(0L))
                    .activeReaders(List.of())
                    .build();
        }

        Set<Long> userIds = activeShelves.stream().map(UserShelf::getUserId).collect(Collectors.toSet());
        Map<Long, SysUser> userMap = sysUserMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity()));
        Map<Long, ReadingProgress> progressMap = readingProgressMapper.selectList(
                new LambdaQueryWrapper<ReadingProgress>()
                        .eq(ReadingProgress::getBookId, bookId)
                        .in(ReadingProgress::getUserId, userIds)
        ).stream().collect(Collectors.toMap(ReadingProgress::getUserId, Function.identity(), (a, b) -> a));

        List<BookDeleteCheckResponse.ActiveReaderInfo> readers = activeShelves.stream().map(shelf -> {
            SysUser user = userMap.get(shelf.getUserId());
            ReadingProgress prog = progressMap.get(shelf.getUserId());
            return BookDeleteCheckResponse.ActiveReaderInfo.builder()
                    .userId(shelf.getUserId())
                    .nickname(user != null ? user.getNickname() : "用户#" + shelf.getUserId())
                    .progressPercent(prog != null && prog.getProgressPercent() != null
                            ? prog.getProgressPercent() : BigDecimal.ZERO)
                    .lastReadAt(shelf.getLastReadAt())
                    .build();
        }).toList();

        return BookDeleteCheckResponse.builder()
                .bookId(book.getId())
                .title(book.getTitle())
                .fileSize(Optional.ofNullable(book.getFileSize()).orElse(0L))
                .activeReaders(readers)
                .build();
    }

    /**
     * 彻底删除书籍并物理回收 ECS 磁盘空间（事务提交后再删盘，可选保留已读成员的轻量已读足迹）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteBookAndReclaimSpace(Long bookId, boolean preserveHistory) {
        Book book = requireBook(bookId);

        if (preserveHistory) {
            List<UserShelf> finishedShelves = userShelfMapper.selectList(
                    new LambdaQueryWrapper<UserShelf>()
                            .eq(UserShelf::getBookId, bookId)
                            .eq(UserShelf::getShelfStatus, ShelfStatus.FINISHED)
            );
            for (UserShelf shelf : finishedShelves) {
                ReadingHistory history = new ReadingHistory();
                history.setUserId(shelf.getUserId());
                history.setBookTitle(book.getTitle());
                history.setBookAuthor(Optional.ofNullable(book.getAuthor()).orElse(""));
                history.setFinishedAt(shelf.getUpdatedAt() != null ? shelf.getUpdatedAt() : LocalDateTime.now());
                readingHistoryMapper.insert(history);
            }
        }

        // 收集需要清理的失败任务遗留临时目录
        List<ConvertTask> tasks = convertTaskMapper.selectList(
                new LambdaQueryWrapper<ConvertTask>().eq(ConvertTask::getBookId, bookId)
        );
        List<Path> tmpDirsToClean = new ArrayList<>();
        for (ConvertTask t : tasks) {
            if (ConvertTaskService.TYPE_INGEST.equals(t.getTaskType()) && t.getSourceTmpPath() != null) {
                try {
                    Path p = storageService.resolveSafe(t.getSourceTmpPath());
                    if (p.getParent() != null && p.getParent().startsWith(storageService.getRootPath().resolve("tmp"))) {
                        tmpDirsToClean.add(p.getParent());
                    }
                } catch (Exception ignored) {
                }
            }
        }

        // 删除全部关联表记录
        bookmarkMapper.delete(new LambdaQueryWrapper<Bookmark>().eq(Bookmark::getBookId, bookId));
        readingProgressMapper.delete(new LambdaQueryWrapper<ReadingProgress>().eq(ReadingProgress::getBookId, bookId));
        userShelfMapper.delete(new LambdaQueryWrapper<UserShelf>().eq(UserShelf::getBookId, bookId));
        convertTaskMapper.delete(new LambdaQueryWrapper<ConvertTask>().eq(ConvertTask::getBookId, bookId));
        bookMapper.deleteById(bookId);

        // 仅在数据库事务提交成功后物理删除磁盘文件与临时目录
        List<String> filesToDelete = new ArrayList<>();
        if (book.getFilePath() != null) filesToDelete.add(book.getFilePath());
        if (book.getCoverPath() != null) filesToDelete.add(book.getCoverPath());
        storageService.deleteFilesAfterCommit(filesToDelete);

        if (!tmpDirsToClean.isEmpty()) {
            runAfterCommit(() -> tmpDirsToClean.forEach(storageService::deleteDirectoryQuietly));
        }
        log.info("Scheduled physical reclamation for deleted book id={}, title={}", bookId, book.getTitle());
    }

    /**
     * 校验当前登录用户对某本书的阅读可见权限（严防普通家庭成员越权读取 ADMIN_ONLY 书籍）。
     */
    public Book getVisibleBookOrThrow(Long bookId) {
        Book book = requireBook(bookId);
        if (!SecurityUtils.isAdmin()) {
            if (book.getVisibility() != BookVisibility.FAMILY) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该书籍");
            }
            if (book.getStatus() != BookStatus.READY) {
                throw new BusinessException(ErrorCode.BOOK_NOT_READY);
            }
        }
        return book;
    }

    public BookDetailResponse getBookDetailForCurrentUser(Long bookId) {
        Book book = getVisibleBookOrThrow(bookId);
        Long userId = SecurityUtils.getCurrentUserId();

        String categoryName = null;
        if (book.getCategoryId() != null) {
            Category cat = categoryMapper.selectById(book.getCategoryId());
            if (cat != null) {
                categoryName = cat.getName();
            }
        }

        UserShelf shelf = userShelfMapper.selectOne(
                new LambdaQueryWrapper<UserShelf>()
                        .eq(UserShelf::getUserId, userId)
                        .eq(UserShelf::getBookId, bookId)
        );
        ReadingProgress progress = readingProgressMapper.selectOne(
                new LambdaQueryWrapper<ReadingProgress>()
                        .eq(ReadingProgress::getUserId, userId)
                        .eq(ReadingProgress::getBookId, bookId)
        );

        return BookDetailResponse.builder()
                .id(book.getId())
                .bookUuid(book.getBookUuid())
                .title(book.getTitle())
                .author(book.getAuthor())
                .description(book.getDescription())
                .language(book.getLanguage())
                .categoryId(book.getCategoryId())
                .categoryName(categoryName)
                .tags(book.getTags())
                .originalFormat(book.getOriginalFormat())
                .targetFormat(book.getTargetFormat())
                .fileSize(book.getFileSize())
                .pageCount(book.getPageCount())
                .wordCount(book.getWordCount())
                .visibility(book.getVisibility())
                .status(book.getStatus())
                .coverUrl(book.getCoverPath() != null ? "/api/books/" + book.getId() + "/cover" : null)
                .downloadUrl(book.getStatus() == BookStatus.READY ? "/api/books/" + book.getId() + "/download" : null)
                .shelfStatus(shelf != null ? shelf.getShelfStatus() : null)
                .progressPercent(progress != null ? progress.getProgressPercent() : BigDecimal.ZERO)
                .currentChapter(progress != null ? progress.getChapterTitle() : "")
                .createdAt(book.getCreatedAt())
                .build();
    }

    private Book requireBook(Long bookId) {
        Book book = bookMapper.selectById(bookId);
        if (book == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "书籍不存在");
        }
        return book;
    }

    private String saveAndComputeSha256(MultipartFile file, Path target) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        try (InputStream rawIn = file.getInputStream();
             DigestInputStream dis = new DigestInputStream(rawIn, md);
             OutputStream out = Files.newOutputStream(target)) {
            dis.transferTo(out);
        }
        return HexFormat.of().formatHex(md.digest());
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private String extractExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return (dot >= 0 && dot < filename.length() - 1) ? filename.substring(dot + 1) : "";
    }

    private String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    private String sanitizeFileName(String name) {
        String cleaned = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (cleaned.isEmpty()) {
            return "book";
        }
        return cleaned.length() > 80 ? cleaned.substring(0, 80) : cleaned;
    }
}
