package com.homeread.module.book.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.homeread.common.enums.BookFormat;
import com.homeread.common.enums.BookStatus;
import com.homeread.common.enums.BookVisibility;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("book")
public class Book {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String bookUuid;
    private String title;
    private String author;
    private String description;
    private String language;
    private Long categoryId;
    private String tags;
    private BookFormat originalFormat;
    private BookFormat targetFormat;
    private String filePath;
    private Long fileSize;
    private String fileSha256;
    private String coverPath;
    private Integer pageCount;
    private Integer wordCount;
    private BookVisibility visibility;
    private BookStatus status;
    private String errorMessage;
    private Long uploaderId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
