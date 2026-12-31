package com.homeread.module.book.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.homeread.common.api.ApiResponse;
import com.homeread.common.api.PageResult;
import com.homeread.common.enums.BookVisibility;
import com.homeread.module.book.dto.BookDeleteCheckResponse;
import com.homeread.module.book.dto.BookUploadResponse;
import com.homeread.module.book.dto.UpdateBookRequest;
import com.homeread.module.book.entity.Book;
import com.homeread.module.book.mapper.BookMapper;
import com.homeread.module.book.service.BookService;
import com.homeread.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@Tag(name = "管理端-书库与上传管理")
@RestController
@RequestMapping("/api/admin/books")
@RequiredArgsConstructor
public class AdminBookController {

    private final BookMapper bookMapper;
    private final BookService bookService;

    @Operation(summary = "管理端分页查询全部书籍（含处理中/失败/私有）")
    @GetMapping
    public ApiResponse<PageResult<Book>> listAll(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) BookVisibility visibility,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String keyword) {

        LambdaQueryWrapper<Book> wrapper = new LambdaQueryWrapper<>();
        if (visibility != null) {
            wrapper.eq(Book::getVisibility, visibility);
        }
        if (categoryId != null) {
            wrapper.eq(Book::getCategoryId, categoryId);
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(Book::getTitle, kw).or().like(Book::getAuthor, kw));
        }
        wrapper.orderByDesc(Book::getCreatedAt);

        Page<Book> result = bookMapper.selectPage(new Page<>(page, size), wrapper);
        return ApiResponse.ok(PageResult.of(result));
    }

    @Operation(summary = "上传电子书（支持 PDF/EPUB/MOBI/AZW3/TXT，自动去重并进入串行转码队列）")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<BookUploadResponse> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "FAMILY") BookVisibility visibility,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String chapterRegex) {
        BookUploadResponse resp = bookService.uploadBook(
                file, visibility, categoryId, chapterRegex, SecurityUtils.getCurrentUserId()
        );
        return ApiResponse.ok(resp);
    }

    @Operation(summary = "编辑书籍元数据与家庭可见范围")
    @PutMapping("/{id}")
    public ApiResponse<Book> update(@PathVariable Long id, @Valid @RequestBody UpdateBookRequest request) {
        return ApiResponse.ok(bookService.updateBook(id, request));
    }

    @Operation(summary = "手动上传替换封面图（自动压缩为 <30KB JPEG）")
    @PostMapping(value = "/{id}/cover", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Book> updateCover(@PathVariable Long id, @RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(bookService.updateCover(id, file));
    }

    @Operation(summary = "对纯文字 PDF 手动触发重排转为标准 EPUB")
    @PostMapping("/{id}/to-epub")
    public ApiResponse<Map<String, Long>> convertPdfToEpub(@PathVariable Long id) {
        Long taskId = bookService.triggerPdfToEpub(id);
        return ApiResponse.ok(Map.of("taskId", taskId));
    }

    @Operation(summary = "删书前防误删检测（返回正在阅读该书的家人名单与进度）")
    @GetMapping("/{id}/delete-check")
    public ApiResponse<BookDeleteCheckResponse> deleteCheck(@PathVariable Long id) {
        return ApiResponse.ok(bookService.checkBeforeDelete(id));
    }

    @Operation(summary = "彻底删除书籍并物理释放 ECS 磁盘空间（可选保留已读轻足迹）")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(
            @PathVariable Long id,
            @RequestParam(defaultValue = "true") boolean preserveHistory) {
        bookService.deleteBookAndReclaimSpace(id, preserveHistory);
        return ApiResponse.ok();
    }
}
