package com.homeread.module.book.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.homeread.common.api.ApiResponse;
import com.homeread.common.api.ErrorCode;
import com.homeread.common.api.PageResult;
import com.homeread.common.enums.BookFormat;
import com.homeread.common.enums.BookStatus;
import com.homeread.common.enums.BookVisibility;
import com.homeread.common.exception.BusinessException;
import com.homeread.module.book.dto.BookDetailResponse;
import com.homeread.module.book.entity.Book;
import com.homeread.module.book.mapper.BookMapper;
import com.homeread.module.book.service.BookService;
import com.homeread.module.storage.service.FileDownloadHelper;
import com.homeread.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.Locale;

@Tag(name = "阅读端-书库浏览与下载")
@RestController
@RequestMapping("/api/books")
@RequiredArgsConstructor
public class BookController {

    private final BookMapper bookMapper;
    private final BookService bookService;
    private final FileDownloadHelper fileDownloadHelper;

    @Operation(summary = "分页查询当前账号可见的已上架书籍")
    @GetMapping
    public ApiResponse<PageResult<Book>> pageBooks(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) BookFormat format,
            @RequestParam(required = false) String keyword) {

        LambdaQueryWrapper<Book> wrapper = new LambdaQueryWrapper<Book>()
                .eq(Book::getStatus, BookStatus.READY);

        if (!SecurityUtils.isAdmin()) {
            wrapper.eq(Book::getVisibility, BookVisibility.FAMILY);
        }
        if (categoryId != null) {
            wrapper.eq(Book::getCategoryId, categoryId);
        }
        if (format != null) {
            wrapper.eq(Book::getTargetFormat, format);
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(Book::getTitle, kw)
                    .or().like(Book::getAuthor, kw)
                    .or().like(Book::getTags, kw));
        }
        wrapper.orderByDesc(Book::getCreatedAt);

        Page<Book> result = bookMapper.selectPage(new Page<>(page, size), wrapper);
        return ApiResponse.ok(PageResult.of(result));
    }

    @Operation(summary = "获取单本书籍详情（含当前用户书架状态与阅读进度）")
    @GetMapping("/{id}")
    public ApiResponse<BookDetailResponse> detail(@PathVariable Long id) {
        return ApiResponse.ok(bookService.getBookDetailForCurrentUser(id));
    }

    @Operation(summary = "下载电子书文件（生产走 Nginx X-Accel-Redirect，支持 HTTP 206 断点续传）")
    @GetMapping("/{id}/download")
    public ResponseEntity<StreamingResponseBody> download(@PathVariable Long id, @RequestHeader HttpHeaders requestHeaders) {
        Book book = bookService.getVisibleBookOrThrow(id);
        if (book.getStatus() != BookStatus.READY || book.getFilePath() == null) {
            throw new BusinessException(ErrorCode.BOOK_NOT_READY);
        }
        String ext = book.getTargetFormat().name().toLowerCase(Locale.ROOT);
        MediaType mediaType = book.getTargetFormat() == BookFormat.PDF
                ? MediaType.APPLICATION_PDF
                : MediaType.parseMediaType("application/epub+zip");
        String downloadName = book.getTitle() + "." + ext;
        return fileDownloadHelper.buildDownloadResponse(book.getFilePath(), downloadName, mediaType, false, requestHeaders);
    }

    @Operation(summary = "获取轻量化封面缩略图（<30KB，支持强缓存）")
    @GetMapping("/{id}/cover")
    public ResponseEntity<StreamingResponseBody> cover(@PathVariable Long id, @RequestHeader HttpHeaders requestHeaders) {
        Book book = bookService.getVisibleBookOrThrow(id);
        if (book.getCoverPath() == null || book.getCoverPath().isBlank()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "该书籍暂无封面");
        }
        return fileDownloadHelper.buildDownloadResponse(
                book.getCoverPath(),
                book.getBookUuid() + ".jpg",
                MediaType.IMAGE_JPEG,
                true,
                requestHeaders
        );
    }
}
