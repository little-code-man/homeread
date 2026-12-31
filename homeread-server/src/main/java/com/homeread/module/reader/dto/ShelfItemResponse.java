package com.homeread.module.reader.dto;

import com.homeread.common.enums.BookFormat;
import com.homeread.common.enums.ShelfStatus;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
public class ShelfItemResponse {
    private Long bookId;
    private String bookUuid;
    private String title;
    private String author;
    private BookFormat targetFormat;
    private Long fileSize;
    private String coverUrl;
    private ShelfStatus shelfStatus;
    private Boolean pinned;
    private BigDecimal progressPercent;
    private String chapterTitle;
    private LocalDateTime lastReadAt;
}
