package com.homeread.common.api;

import lombok.Getter;

@Getter
public enum ErrorCode {

    SUCCESS(0, "ok"),
    BAD_REQUEST(40000, "请求参数不合法"),
    UNAUTHORIZED(40100, "未登录或登录已过期"),
    FORBIDDEN(40300, "无权访问该资源"),
    NOT_FOUND(40400, "目标资源不存在"),
    CONFLICT(40900, "资源已存在或状态冲突"),
    TOO_MANY_REQUESTS(42900, "操作过于频繁，请稍后再试"),

    // 认证相关
    INVALID_CREDENTIALS(40101, "用户名或密码错误"),
    ACCOUNT_DISABLED(40301, "账号已被禁用，请联系管理员"),
    TOKEN_INVALID(40102, "令牌无效或已过期"),

    // 书籍与转码相关
    UNSUPPORTED_FORMAT(40010, "不支持的电子书格式"),
    DUPLICATE_BOOK(40910, "书库中已存在相同内容的电子书"),
    BOOK_NOT_READY(40011, "书籍正在解析转换中，请稍候"),
    BOOK_IN_USE(40911, "当前有家庭成员正在阅读本书，请二次确认删除"),
    CONVERT_FAILED(50010, "电子书格式转换失败"),
    STORAGE_ERROR(50020, "文件存储或回收操作异常"),

    INTERNAL_ERROR(50000, "服务器内部错误");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
