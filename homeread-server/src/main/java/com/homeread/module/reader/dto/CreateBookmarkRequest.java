package com.homeread.module.reader.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class CreateBookmarkRequest {

    @NotNull(message = "bookId 不能为空")
    private Long bookId;

    @NotBlank(message = "locatorJson 不能为空")
    private String locatorJson;

    @Size(max = 250)
    private String chapterTitle;

    private BigDecimal progressPercent;

    @Size(max = 500)
    private String note;
}
