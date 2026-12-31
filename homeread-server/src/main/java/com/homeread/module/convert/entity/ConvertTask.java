package com.homeread.module.convert.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.homeread.common.enums.BookFormat;
import com.homeread.common.enums.ConvertTaskStatus;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("convert_task")
public class ConvertTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long bookId;
    private String taskType;
    private BookFormat sourceFormat;
    private String sourceTmpPath;
    private BookFormat targetFormat;
    private String chapterRegex;
    private ConvertTaskStatus status;
    private Integer retryCount;
    private String errorMessage;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
