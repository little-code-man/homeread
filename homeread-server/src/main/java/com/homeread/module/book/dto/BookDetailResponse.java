package com.homeread.module.book.dto;

import com.homeread.common.enums.BookFormat;
import com.homeread.common.enums.BookStatus;
import com.homeread.common.enums.BookVisibility;
import com.homeread.common.enums.ShelfStatus;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
public class BookDetailResponse {
    private Long id;
    private String bookUuid;
    private String title;
    private String author;
    private String description;
    private String language;
    private Long categoryId;
    private String categoryName;
    private String tags;
    private BookFormat originalFormat;
    private BookFormat targetFormat;
    private Long fileSize;
    private Integer pageCount;
    private Integer wordCount;
    private BookVisibility visibility;
    private BookStatus status;
    private String coverUrl;
    private String downloadUrl;
    private ShelfStatus shelfStatus;
    private BigDecimal progressPercent;
    private String currentChapter;
    private LocalDateTime createdAt;
}
