-- ============================================================
-- HomeRead v1.0 Initial Schema (MySQL 8.0 / utf8mb4)
-- ============================================================

-- 1. 用户表（管理员 + 家庭成员，无公开注册）
CREATE TABLE IF NOT EXISTS sys_user (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username        VARCHAR(64)  NOT NULL UNIQUE COMMENT '登录账号',
    password_hash   VARCHAR(128) NOT NULL COMMENT 'BCrypt 密码哈希',
    nickname        VARCHAR(64)  NOT NULL COMMENT '展示昵称',
    role            VARCHAR(16)  NOT NULL DEFAULT 'MEMBER' COMMENT 'ADMIN / MEMBER',
    enabled         TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用: 1启用 0禁用',
    last_active_at  DATETIME     NULL COMMENT '最近活跃时间',
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户表';

-- 2. 书籍分类表
CREATE TABLE IF NOT EXISTS category (
    id          BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(64) NOT NULL UNIQUE COMMENT '分类名称',
    sort_order  INT         NOT NULL DEFAULT 0 COMMENT '排序值（越小越靠前）',
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='书籍分类表';

-- 3. 书籍主表
CREATE TABLE IF NOT EXISTS book (
    id               BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    book_uuid        CHAR(36)      NOT NULL UNIQUE COMMENT '对外与文件隔离标识',
    title            VARCHAR(255)  NOT NULL COMMENT '书名',
    author           VARCHAR(255)  NOT NULL DEFAULT '' COMMENT '作者',
    description      TEXT          NULL COMMENT '书籍简介',
    language         VARCHAR(32)   NOT NULL DEFAULT 'zh' COMMENT '语言代码',
    category_id      BIGINT        NULL COMMENT '分类 ID',
    tags             VARCHAR(512)  NOT NULL DEFAULT '' COMMENT '逗号分隔标签',
    original_format  VARCHAR(16)   NOT NULL COMMENT '原始上传格式: PDF/EPUB/MOBI/AZW3/TXT',
    target_format    VARCHAR(16)   NOT NULL COMMENT '最终分发格式: EPUB/PDF',
    file_path        VARCHAR(512)  NULL COMMENT '相对 storage 根目录的文件路径',
    file_size        BIGINT        NOT NULL DEFAULT 0 COMMENT '最终文件字节大小',
    file_sha256      CHAR(64)      NOT NULL COMMENT '原始文件 SHA-256（去重校验）',
    cover_path       VARCHAR(512)  NULL COMMENT '相对 storage 根目录的封面路径 (<30KB)',
    page_count       INT           NOT NULL DEFAULT 0 COMMENT 'PDF 页数或 EPUB 章节数',
    word_count       INT           NOT NULL DEFAULT 0 COMMENT '估算字数',
    visibility       VARCHAR(16)   NOT NULL DEFAULT 'FAMILY' COMMENT 'FAMILY(全家可见) / ADMIN_ONLY(仅管理员)',
    status           VARCHAR(16)   NOT NULL DEFAULT 'PROCESSING' COMMENT 'PROCESSING / READY / FAILED',
    error_message    VARCHAR(512)  NULL COMMENT '解析或转换失败原因',
    uploader_id      BIGINT        NOT NULL COMMENT '上传管理员 ID',
    created_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_book_status_vis (status, visibility),
    INDEX idx_book_category (category_id),
    INDEX idx_book_sha256 (file_sha256),
    INDEX idx_book_title (title(64))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电子书主表';

-- 4. 串行异步格式转换任务表
CREATE TABLE IF NOT EXISTS convert_task (
    id               BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    book_id          BIGINT        NOT NULL COMMENT '关联书籍 ID',
    task_type        VARCHAR(32)   NOT NULL DEFAULT 'INGEST_CONVERT' COMMENT 'INGEST_CONVERT / PDF_TO_EPUB',
    source_format    VARCHAR(16)   NOT NULL COMMENT '源格式',
    source_tmp_path  VARCHAR(512)  NOT NULL COMMENT '临时目录内源文件路径（转完即删）',
    target_format    VARCHAR(16)   NOT NULL DEFAULT 'EPUB' COMMENT '目标格式',
    chapter_regex    VARCHAR(255)  NULL COMMENT 'TXT 可选自定义分章正则',
    status           VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / RUNNING / SUCCESS / FAILED',
    retry_count      INT           NOT NULL DEFAULT 0 COMMENT '重试次数',
    error_message    VARCHAR(1000) NULL COMMENT '失败详情',
    started_at       DATETIME      NULL,
    finished_at      DATETIME      NULL,
    created_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_task_status (status, id),
    INDEX idx_task_book (book_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电子书格式转换任务表';

-- 5. 个人书架表
CREATE TABLE IF NOT EXISTS user_shelf (
    id            BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id       BIGINT      NOT NULL COMMENT '用户 ID',
    book_id       BIGINT      NOT NULL COMMENT '书籍 ID',
    shelf_status  VARCHAR(16) NOT NULL DEFAULT 'READING' COMMENT 'READING / WANT / FINISHED',
    pinned        TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '是否置顶',
    last_read_at  DATETIME    NULL COMMENT '最近阅读时间',
    created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_shelf_user_book (user_id, book_id),
    INDEX idx_shelf_book_status (book_id, shelf_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='个人书架表';

-- 6. 跨设备阅读进度表
CREATE TABLE IF NOT EXISTS reading_progress (
    id                BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id           BIGINT        NOT NULL,
    book_id           BIGINT        NOT NULL,
    locator_json      TEXT          NOT NULL COMMENT 'EPUB Readium Locator/CFI 或 PDF 页码缩放 JSON',
    chapter_title     VARCHAR(255)  NOT NULL DEFAULT '' COMMENT '当前章节标题',
    progress_percent  DECIMAL(5, 2) NOT NULL DEFAULT 0.00 COMMENT '总体进度百分比 0.00~100.00',
    page_number       INT           NOT NULL DEFAULT 0 COMMENT 'PDF 页码（可选）',
    device_name       VARCHAR(128)  NOT NULL DEFAULT '' COMMENT '最近同步设备名',
    updated_at        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_progress_user_book (user_id, book_id),
    INDEX idx_progress_book (book_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='跨设备阅读进度表';

-- 7. 个人书签表
CREATE TABLE IF NOT EXISTS bookmark (
    id                BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id           BIGINT        NOT NULL,
    book_id           BIGINT        NOT NULL,
    locator_json      TEXT          NOT NULL COMMENT '精确书签位置 JSON',
    chapter_title     VARCHAR(255)  NOT NULL DEFAULT '' COMMENT '所属章节名',
    progress_percent  DECIMAL(5, 2) NOT NULL DEFAULT 0.00 COMMENT '书签所处百分比',
    note              VARCHAR(500)  NOT NULL DEFAULT '' COMMENT '书签备注/摘录片段',
    created_at        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_bookmark_user_book (user_id, book_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='个人书签表';

-- 8. 个人阅读器排版与主题偏好表
CREATE TABLE IF NOT EXISTS reader_preference (
    id           BIGINT   NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id      BIGINT   NOT NULL UNIQUE,
    config_json  TEXT     NOT NULL COMMENT '字体/字号/行距/页边距/主题/翻页模式等 JSON',
    updated_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='阅读器个人偏好设置表';

-- 9. 轻量已读足迹表（物理删书回收 ECS 磁盘空间后，可选保留几十字节记录）
CREATE TABLE IF NOT EXISTS reading_history (
    id           BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    book_title   VARCHAR(255) NOT NULL,
    book_author  VARCHAR(255) NOT NULL DEFAULT '',
    finished_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_history_user (user_id, finished_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='已读轻足迹记录表';

-- 10. Android APK 版本发布表（家庭应用内自更新）
CREATE TABLE IF NOT EXISTS app_release (
    id             BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    version_code   INT           NOT NULL UNIQUE COMMENT 'Android versionCode',
    version_name   VARCHAR(32)   NOT NULL COMMENT '展示版本号如 1.0.0',
    apk_path       VARCHAR(512)  NOT NULL COMMENT '相对 storage 根目录的 APK 路径',
    apk_size       BIGINT        NOT NULL DEFAULT 0 COMMENT 'APK 文件大小（字节）',
    apk_sha256     CHAR(64)      NOT NULL COMMENT 'APK 完整性校验 SHA-256',
    release_notes  TEXT          NULL COMMENT '更新日志',
    force_update   TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '是否强制更新',
    created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Android 客户端版本发布表';
