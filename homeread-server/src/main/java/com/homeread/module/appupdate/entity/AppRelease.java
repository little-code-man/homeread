package com.homeread.module.appupdate.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("app_release")
public class AppRelease {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Integer versionCode;
    private String versionName;
    private String apkPath;
    private Long apkSize;
    private String apkSha256;
    private String releaseNotes;
    private Boolean forceUpdate;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
