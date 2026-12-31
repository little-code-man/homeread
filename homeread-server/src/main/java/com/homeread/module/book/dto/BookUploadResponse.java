package com.homeread.module.book.dto;

import com.homeread.common.enums.BookFormat;
import com.homeread.common.enums.BookStatus;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class BookUploadResponse {
    private Long bookId;
    private Long taskId;
    private String title;
    private BookFormat originalFormat;
    private BookFormat targetFormat;
    private BookStatus status;
}
