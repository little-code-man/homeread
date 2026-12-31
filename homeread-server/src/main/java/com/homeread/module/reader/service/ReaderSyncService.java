package com.homeread.module.reader.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.homeread.common.api.ErrorCode;
import com.homeread.common.enums.BookStatus;
import com.homeread.common.enums.BookVisibility;
import com.homeread.common.enums.ShelfStatus;
import com.homeread.common.exception.BusinessException;
import com.homeread.module.book.entity.Book;
import com.homeread.module.book.mapper.BookMapper;
import com.homeread.module.book.service.BookService;
import com.homeread.module.reader.dto.CreateBookmarkRequest;
import com.homeread.module.reader.dto.ShelfItemResponse;
import com.homeread.module.reader.dto.ShelfUpsertRequest;
import com.homeread.module.reader.dto.SyncProgressRequest;
import com.homeread.module.reader.entity.*;
import com.homeread.module.reader.mapper.*;
import com.homeread.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReaderSyncService {

    private final BookService bookService;
    private final BookMapper bookMapper;
    private final UserShelfMapper userShelfMapper;
    private final ReadingProgressMapper readingProgressMapper;
    private final BookmarkMapper bookmarkMapper;
    private final ReaderPreferenceMapper readerPreferenceMapper;
    private final ReadingHistoryMapper readingHistoryMapper;

    public List<ShelfItemResponse> listUserShelf(Long userId, ShelfStatus filterStatus) {
        LambdaQueryWrapper<UserShelf> wrapper = new LambdaQueryWrapper<UserShelf>()
                .eq(UserShelf::getUserId, userId)
                .orderByDesc(UserShelf::getPinned, UserShelf::getLastReadAt, UserShelf::getUpdatedAt);
        if (filterStatus != null) {
            wrapper.eq(UserShelf::getShelfStatus, filterStatus);
        }
        List<UserShelf> shelves = userShelfMapper.selectList(wrapper);
        if (shelves.isEmpty()) {
            return List.of();
        }

        Set<Long> bookIds = shelves.stream().map(UserShelf::getBookId).collect(Collectors.toSet());
        Map<Long, Book> bookMap = bookMapper.selectBatchIds(bookIds).stream()
                .collect(Collectors.toMap(Book::getId, Function.identity()));
        Map<Long, ReadingProgress> progressMap = readingProgressMapper.selectList(
                new LambdaQueryWrapper<ReadingProgress>()
                        .eq(ReadingProgress::getUserId, userId)
                        .in(ReadingProgress::getBookId, bookIds)
        ).stream().collect(Collectors.toMap(ReadingProgress::getBookId, Function.identity(), (a, b) -> a));

        boolean isAdmin = SecurityUtils.isAdmin();
        List<ShelfItemResponse> result = new ArrayList<>();
        for (UserShelf shelf : shelves) {
            Book book = bookMap.get(shelf.getBookId());
            if (book == null || book.getStatus() != BookStatus.READY) {
                continue;
            }
            if (!isAdmin && book.getVisibility() != BookVisibility.FAMILY) {
                continue;
            }
            ReadingProgress prog = progressMap.get(book.getId());
            result.add(ShelfItemResponse.builder()
                    .bookId(book.getId())
                    .bookUuid(book.getBookUuid())
                    .title(book.getTitle())
                    .author(book.getAuthor())
                    .targetFormat(book.getTargetFormat())
                    .fileSize(book.getFileSize())
                    .coverUrl(book.getCoverPath() != null ? "/api/books/" + book.getId() + "/cover" : null)
                    .shelfStatus(shelf.getShelfStatus())
                    .pinned(Boolean.TRUE.equals(shelf.getPinned()))
                    .progressPercent(prog != null && prog.getProgressPercent() != null ? prog.getProgressPercent() : BigDecimal.ZERO)
                    .chapterTitle(prog != null ? prog.getChapterTitle() : "")
                    .lastReadAt(shelf.getLastReadAt())
                    .build());
        }
        return result;
    }

    /**
     * 供 Android App 同步检测手机本地已缓存的 bookIds 中哪些已在云端被管理员删除/下架，
     * 从而温和提示用户清理手机本地缓存释放空间。
     */
    public List<Long> findDeletedBookIds(List<Long> cachedBookIds) {
        if (cachedBookIds == null || cachedBookIds.isEmpty()) {
            return List.of();
        }
        boolean isAdmin = SecurityUtils.isAdmin();
        List<Book> existing = bookMapper.selectBatchIds(cachedBookIds);
        Set<Long> validIds = existing.stream()
                .filter(b -> b.getStatus() == BookStatus.READY)
                .filter(b -> isAdmin || b.getVisibility() == BookVisibility.FAMILY)
                .map(Book::getId)
                .collect(Collectors.toSet());
        return cachedBookIds.stream().filter(id -> !validIds.contains(id)).distinct().toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public UserShelf upsertShelf(Long userId, Long bookId, ShelfUpsertRequest req) {
        bookService.getVisibleBookOrThrow(bookId);

        UserShelf shelf = userShelfMapper.selectOne(
                new LambdaQueryWrapper<UserShelf>()
                        .eq(UserShelf::getUserId, userId)
                        .eq(UserShelf::getBookId, bookId)
        );
        if (shelf == null) {
            shelf = new UserShelf();
            shelf.setUserId(userId);
            shelf.setBookId(bookId);
            shelf.setShelfStatus(req.getShelfStatus() != null ? req.getShelfStatus() : ShelfStatus.WANT);
            shelf.setPinned(Boolean.TRUE.equals(req.getPinned()));
            userShelfMapper.insert(shelf);
        } else {
            if (req.getShelfStatus() != null) {
                shelf.setShelfStatus(req.getShelfStatus());
            }
            if (req.getPinned() != null) {
                shelf.setPinned(req.getPinned());
            }
            userShelfMapper.updateById(shelf);
        }
        return shelf;
    }

    public void removeFromShelf(Long userId, Long bookId) {
        userShelfMapper.delete(new LambdaQueryWrapper<UserShelf>()
                .eq(UserShelf::getUserId, userId)
                .eq(UserShelf::getBookId, bookId));
    }

    public ReadingProgress getProgress(Long userId, Long bookId) {
        bookService.getVisibleBookOrThrow(bookId);
        return readingProgressMapper.selectOne(
                new LambdaQueryWrapper<ReadingProgress>()
                        .eq(ReadingProgress::getUserId, userId)
                        .eq(ReadingProgress::getBookId, bookId)
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public ReadingProgress syncProgress(Long userId, Long bookId, SyncProgressRequest req) {
        bookService.getVisibleBookOrThrow(bookId);
        LocalDateTime now = LocalDateTime.now();

        ReadingProgress progress = readingProgressMapper.selectOne(
                new LambdaQueryWrapper<ReadingProgress>()
                        .eq(ReadingProgress::getUserId, userId)
                        .eq(ReadingProgress::getBookId, bookId)
        );
        BigDecimal percent = req.getProgressPercent() != null ? req.getProgressPercent() : BigDecimal.ZERO;
        if (progress == null) {
            progress = new ReadingProgress();
            progress.setUserId(userId);
            progress.setBookId(bookId);
            progress.setLocatorJson(req.getLocatorJson());
            progress.setChapterTitle(Optional.ofNullable(req.getChapterTitle()).orElse(""));
            progress.setProgressPercent(percent);
            progress.setPageNumber(Optional.ofNullable(req.getPageNumber()).orElse(0));
            progress.setDeviceName(Optional.ofNullable(req.getDeviceName()).orElse(""));
            progress.setUpdatedAt(now);
            readingProgressMapper.insert(progress);
        } else {
            progress.setLocatorJson(req.getLocatorJson());
            progress.setChapterTitle(Optional.ofNullable(req.getChapterTitle()).orElse(""));
            progress.setProgressPercent(percent);
            progress.setPageNumber(Optional.ofNullable(req.getPageNumber()).orElse(0));
            progress.setDeviceName(Optional.ofNullable(req.getDeviceName()).orElse(""));
            progress.setUpdatedAt(now);
            readingProgressMapper.updateById(progress);
        }

        // 联动个人书架：打开阅读即自动加入「在读」并刷新最近阅读时间
        UserShelf shelf = userShelfMapper.selectOne(
                new LambdaQueryWrapper<UserShelf>()
                        .eq(UserShelf::getUserId, userId)
                        .eq(UserShelf::getBookId, bookId)
        );
        if (shelf == null) {
            shelf = new UserShelf();
            shelf.setUserId(userId);
            shelf.setBookId(bookId);
            shelf.setShelfStatus(ShelfStatus.READING);
            shelf.setPinned(false);
            shelf.setLastReadAt(now);
            userShelfMapper.insert(shelf);
        } else {
            if (shelf.getShelfStatus() == ShelfStatus.WANT) {
                shelf.setShelfStatus(ShelfStatus.READING);
            }
            shelf.setLastReadAt(now);
            userShelfMapper.updateById(shelf);
        }

        return progress;
    }

    public List<Bookmark> listBookmarks(Long userId, Long bookId) {
        bookService.getVisibleBookOrThrow(bookId);
        return bookmarkMapper.selectList(
                new LambdaQueryWrapper<Bookmark>()
                        .eq(Bookmark::getUserId, userId)
                        .eq(Bookmark::getBookId, bookId)
                        .orderByDesc(Bookmark::getCreatedAt)
        );
    }

    public Bookmark createBookmark(Long userId, CreateBookmarkRequest req) {
        bookService.getVisibleBookOrThrow(req.getBookId());
        Bookmark bm = new Bookmark();
        bm.setUserId(userId);
        bm.setBookId(req.getBookId());
        bm.setLocatorJson(req.getLocatorJson());
        bm.setChapterTitle(Optional.ofNullable(req.getChapterTitle()).orElse(""));
        bm.setProgressPercent(req.getProgressPercent() != null ? req.getProgressPercent() : BigDecimal.ZERO);
        bm.setNote(Optional.ofNullable(req.getNote()).orElse(""));
        bookmarkMapper.insert(bm);
        return bm;
    }

    public void deleteBookmark(Long userId, Long bookmarkId) {
        Bookmark existing = bookmarkMapper.selectById(bookmarkId);
        if (existing == null) {
            return;
        }
        if (!existing.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权删除他人书签");
        }
        bookmarkMapper.deleteById(bookmarkId);
    }

    public String getPreferenceJson(Long userId) {
        ReaderPreference pref = readerPreferenceMapper.selectOne(
                new LambdaQueryWrapper<ReaderPreference>().eq(ReaderPreference::getUserId, userId)
        );
        return pref != null ? pref.getConfigJson() : "{}";
    }

    public String savePreferenceJson(Long userId, String configJson) {
        String safeJson = (configJson == null || configJson.isBlank()) ? "{}" : configJson;
        ReaderPreference pref = readerPreferenceMapper.selectOne(
                new LambdaQueryWrapper<ReaderPreference>().eq(ReaderPreference::getUserId, userId)
        );
        if (pref == null) {
            pref = new ReaderPreference();
            pref.setUserId(userId);
            pref.setConfigJson(safeJson);
            readerPreferenceMapper.insert(pref);
        } else {
            pref.setConfigJson(safeJson);
            readerPreferenceMapper.updateById(pref);
        }
        return pref.getConfigJson();
    }

    public List<ReadingHistory> listReadingHistory(Long userId) {
        return readingHistoryMapper.selectList(
                new LambdaQueryWrapper<ReadingHistory>()
                        .eq(ReadingHistory::getUserId, userId)
                        .orderByDesc(ReadingHistory::getFinishedAt)
        );
    }
}
