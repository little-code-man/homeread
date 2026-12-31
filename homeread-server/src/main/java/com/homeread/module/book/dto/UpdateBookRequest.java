package com.homeread.module.book.dto;

import com.homeread.common.enums.BookVisibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateBookRequest {

    @NotBlank(message = "书名不能为空")
    @Size(max = 250, message = "书名不能超过 250 字")
    private String title;

    @Size(max = 250, message = "作者不能超过 250 字")
    private String author;

    @Size(max = 4000, message = "简介不能超过 4000 字")
    private String description;

    private Long categoryId;

    @Size(max = 500, message = "标签不能超过 500 字")
    private String tags;

    private BookVisibility visibility;
}
