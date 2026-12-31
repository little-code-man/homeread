# 家阅（HomeRead）— 技术选型与系统架构设计文档

| 文档项 | 内容 |
| :--- | :--- |
| **文档版本** | **v1.0** |
| **对应需求** | [PRD.md](file:///d:/work/code/docs/PRD.md)（v1.0 定稿） |
| **部署目标** | 阿里云 ECS 华东1（杭州），2核 2G，1~5Mbps 带宽，初期公网 IP 访问（预留平滑升级域名 + HTTPS） |
| **系统形态** | Android 原生阅读 App + Vue 3 极简管理后台 + Java 21 单体模块化后端 |

---

## 1. 总体架构图

```mermaid
flowchart TB
    subgraph Clients["客户端"]
        App["Android 手机阅读 App<br/>(Kotlin + Compose + Readium + PDF切白边)"]
        Admin["PC 浏览器 Web 管理后台<br/>(Vue 3 + TypeScript + Element Plus)"]
    end

    subgraph ECS["阿里云 ECS（杭州 2核 2G / Docker Compose）"]
        Nginx["Nginx 网关容器 (~30MB)<br/>• /admin/ 托管 Vue 静态资源<br/>• /api/ 反向代理至后端<br/>• X-Accel-Redirect 零拷贝断点续传下载"]

        subgraph Backend["homeread-server 容器 (~650MB, Java 21 + Spring Boot 3)"]
            API["REST API + Spring Security JWT<br/>• 认证与可见性鉴权<br/>• 书库/书架/进度/书签同步<br/>• APK 更新检查与磁盘监控"]
            Cache["Caffeine 进程内缓存<br/>(替代 Redis)"]
            Queue["单线程串行转换队列 (并发=1)<br/>• TXT/EPUB/PDF: 纯 Java 引擎<br/>• MOBI/AZW3: 轻量 Python KindleUnpack"]
            GC["StorageLifecycleService<br/>• 转码完即删原文件<br/>• 删书防误删 + 事务后物理删除<br/>• 每日定时巡检清理孤儿/临时文件"]
        end

        DB["MySQL 8.0 容器 (~220MB)<br/>(2G 内存调优 my.cnf + Flyway 迁移)"]

        subgraph Storage["宿主机数据卷 /data/homeread/"]
            Books["books/（标准 EPUB & 原版 PDF）"]
            Covers["covers/（<30KB 压缩封面）"]
            Apks["apks/（最新 Android APK）"]
            Tmp["tmp/（临时工作区，用完即删）"]
        end
    end

    App -- "HTTPS/HTTP + JWT<br/>(JSON 同步 + Range 下载)" --> Nginx
    Admin -- "HTTPS/HTTP + JWT<br/>(批量上传 / 队列 / 账号管理)" --> Nginx
    Nginx -- "/api/*" --> API
    Nginx -. "X-Accel-Redirect 内部零拷贝读盘" .-> Storage
    API --> Cache
    API --> DB
    API --> Queue
    Queue --> Storage
    Queue --> DB
    GC --> Storage
    GC --> DB
```

---

## 2. 分层技术选型清单

### 2.1 Java 后端（`homeread-server`）

| 模块 | 技术选型 | 选型理由（结合 2核 2G 约束） |
| :--- | :--- | :--- |
| **JDK** | **Java 21 LTS** | 现代长期支持版本，GC 与内存表现优秀，原生支持虚拟线程 |
| **核心框架** | **Spring Boot 3.4.x** | 单体模块化（拒绝微服务），单 JAR 部署、生态最成熟 |
| **持久层** | **MyBatis-Plus 3.5.x** | 国内主流，分页与定制 SQL 顺手，兼顾开发效率与可控性 |
| **数据库** | **MySQL 8.0**（低内存调优） | 最熟悉的 Java 生态数据库，通过调优参数稳压在 ~220MB 内存 |
| **库表迁移** | **Flyway** | SQL 脚本版本化管理，ECS 启动自动建表和升级，告别手动贴 SQL |
| **安全鉴权** | **Spring Security 6 + JWT** | 双令牌（Access + Refresh Token）无状态鉴权，BCrypt 密码加密 |
| **轻量缓存** | **Caffeine** | 进程内高性能缓存，直接替代 Redis，节省一个独立服务进程 |
| **电子书解析（纯 Java）** | `Apache PDFBox 3.x`<br>`Jsoup` + JDK `ZipFile`<br>`juniversalchardet`<br>`Thumbnailator` | • PDFBox：流式提取 PDF 元数据、目录、首页渲染、纯文字重排<br>• Jsoup/ZipFile：EPUB 清洗与 EPUB 3 打包<br>• juniversalchardet：精准识别 TXT 中文编码（UTF-8/GB18030/GBK）<br>• Thumbnailator：封面与超大插图等比压缩 |
| **Kindle 格式转换** | **Python 3 + 轻量 `KindleUnpack`** | 仅 ~1MB 脚本体积，无损解包 MOBI / AZW3 (KF8) 为标准 EPUB；由 Java 单线程 `ProcessBuilder` 按需拉起，转换仅占 ~50MB 内存，退出即 100% 释放，彻底避开重型 Calibre 爆内存风险 |

### 2.2 Android 原生阅读 App（`homeread-android`）

| 模块 | 技术选型 | 选型理由（面向极致阅读体验） |
| :--- | :--- | :--- |
| **语言与 UI** | **Kotlin + Jetpack Compose + Material 3** | 现代声明式 UI，流畅度高、代码简洁，Kotlin 与 Java 同属 JVM 生态 |
| **架构与基础组件** | **MVVM + Hilt + Coroutines/Flow**<br>`Retrofit + OkHttp`、`Room`、`DataStore`、`Coil` | • Room：本地离线书架、缓存索引、阅读进度与离线队列<br>• DataStore：用户排版偏好与服务器地址配置<br>• Coil：封面图内存 + 磁盘二级缓存，列表秒开省流量 |
| **EPUB 3 阅读引擎** | **Readium Kotlin Toolkit**<br>(`readium-shared` / `streamer` / `navigator`) | 开源界商业级 EPUB 3 内核：原生支持 EPUB 3 排版、精确 `Locator/CFI` 跨设备定位、**内置 `SearchService` 全书文本检索**、完整排版/字体/主题控制、平滑翻页与滚动模式 |
| **仿真翻页增强策略** | 渐进式实现（先稳后炫） | Readium 原生提供平滑覆盖翻页与上下连续滚动；针对「仿真翻页动画」，架构上解耦阅读视图接口，v1.0 可在纯文本流式视图或自定义翻页过渡层实现，确保排版零错位 |
| **PDF 阅读与检索引擎** | Android 原生 **`PdfRenderer`** + **`PDFBox-Android`** | • `PdfRenderer` 渲染高清页面，在 Bitmap 层实时检测四周空白像素实现**自动切白边**与夜间反色滤镜<br>• `PDFBox-Android` 负责本地解析 PDF 目录大纲与**文字版 PDF 全书搜索**（弥补旧版系统 `PdfRenderer` 无文本搜索的短板） |
| **Android 原生体验** | 原生系统能力直调 | 物理音量键翻页拦截、阅读页独立亮度控制、防自动息屏、内置精简版精选阅读字体（如思源宋体/楷体）、`FileProvider` 应用内 APK 自动安装升级 |

### 2.3 Web 管理后台（`homeread-admin`）

| 模块 | 技术选型 | 选型理由 |
| :--- | :--- | :--- |
| **框架与语言** | **Vue 3 + TypeScript + Vite** | 打包快、体积小、纯静态产物交 Nginx 托管，零 Node 运行内存 |
| **UI 组件库** | **Element Plus** | 表格、批量拖拽上传、队列进度条、磁盘仪表盘开箱即用，非常适合工具型后台 |
| **状态与请求** | **Pinia + Axios** | 轻量清晰，支持上传进度监控与 JWT 自动续期 |

---

## 3. 核心架构专项设计

### 3.1 多格式统一转换流水线（策略模式 + 单线程防 OOM）

为了保护 2核 2G ECS，转换模块采用 **「数据库持久化任务表 + 单线程串行执行器」**：

```mermaid
flowchart LR
    Upload["上传落盘 tmp/"] --> TaskDB["写入 convert_task 表<br/>状态: PENDING"]
    TaskDB --> Worker["单线程执行器<br/>(ThreadPoolExecutor core=1, max=1)"]
    Worker --> Router{"BookConverter 策略路由"}
    Router -- "TXT" --> C1["TxtToEpubConverter<br/>(编码识别→正则分章→EPUB 3)"]
    Router -- "EPUB" --> C2["EpubNormalizeConverter<br/>(结构修复→压大图→提封面)"]
    Router -- "MOBI / AZW3" --> C3["MobiAzw3ToEpubConverter<br/>(KindleUnpack 解包→再走 EPUB 清洗)"]
    Router -- "PDF 默认" --> C4["PdfAnalyzeProcessor<br/>(PDFBox 提元数据/页数/首页封面)"]
    Router -- "PDF 手动转 EPUB" --> C5["PdfToEpubConverter<br/>(PDFBox 提取段落大纲→EPUB 3)"]
    C1 & C2 & C3 & C4 & C5 --> Move["移入正式目录 books/ & covers/"]
    Move --> Clean["finally 清理 tmp/ 与原始上传文件"]
    Clean --> Done["更新书籍状态 READY & 任务 SUCCESS"]
```

**关键可靠性保障**：
1. **单任务并发红线**：`corePoolSize = 1, maxPoolSize = 1`，同一时刻最多只转换 1 本书。
2. **子进程超时与降权**：调用 `KindleUnpack` 时使用 `nice -n 10` 降权避免抢占 API 响应 CPU，设置 **120 秒超时强杀**防止损坏文件卡死进程。
3. **重启自恢复**：Spring Boot 启动钩子（`ApplicationRunner`）扫描 `convert_task` 中上次意外中断的 `RUNNING` 任务，重置为 `PENDING` 或标记失败并清理对应临时目录，确保零丢单。

---

### 3.2 小带宽与零拷贝安全下载（Nginx `X-Accel-Redirect`）

1~5Mbps 带宽下，手机下载一本 30MB PDF 需要约 50~240 秒。如果由 Java Tomcat 线程直接读流写出，不仅占内存，还容易耗尽连接。我们采用经典的 **鉴权与传输分离** 模式：

```mermaid
sequenceDiagram
    participant App as Android App
    participant Nginx as Nginx 网关
    participant Java as Spring Boot 后端
    participant Disk as ECS 磁盘 (/data/homeread)

    App->>Nginx: GET /api/books/{id}/download (携带 JWT + Range 头)
    Nginx->>Java: 转发请求
    Java->>Java: 1. 校验 JWT 身份<br/>2. 校验书籍 visibility 权限（防家人越权下私有书）<br/>3. 查询书籍相对存储路径
    Java-->>Nginx: 200 OK + Header: X-Accel-Redirect: /_internal_files/books/xxx.epub
    Note over Java: Java 线程在几毫秒内立即释放！
    Nginx->>Disk: 内核 sendfile 零拷贝读取文件（保留 Range 偏移）
    Nginx-->>App: 206 Partial Content（流式断点续传）
```

- 封面图接口同样走 `X-Accel-Redirect` + `Cache-Control: public, max-age=2592000`（30 天强缓存），封面小于 `30KB`，书库滑动丝滑省流。
- `/_internal_files/` 在 Nginx 中标记为 `internal;`，外部无法绕过 Java 鉴权直接猜 URL 访问任何书籍！

---

### 3.3 全链路空间回收架构（`StorageLifecycleService`）

针对「读完即删书 + ECS 云盘空间有限」，在架构层确保 **绝对不留垃圾文件**：

1. **转码自动清理（同步回收）**：
   - 上传原始文件统一先落盘到 `storage/tmp/{taskId}/`；
   - 转换成功并将目标 EPUB 和封面原子移动（`Files.move`）到正式目录后，**在 `finally` 块中强制递归删除 `storage/tmp/{taskId}/`**，确保无论成功还是失败，原文件和中间碎片都不留残渣。
2. **安全删书（事务提交后再删物理文件）**：
   - 删除接口分两步：先调用预检接口返回「当前正在阅读该书的家人名单与进度」；
   - 管理员确认删除后，在数据库事务内删除书籍记录（若开启保留已读足迹，同步写入极轻量的 `reading_history` 快照表），并通过 Spring `TransactionSynchronization.afterCommit()` **仅在数据库事务提交成功后才物理删除磁盘上的书籍文件与封面**，避免事务回滚造成文件丢失。
3. **每日巡检 + 手动一键清理（兜底防泄漏）**：
   - 每日凌晨 03:00 执行 `@Scheduled` 任务：
     - 清理 `storage/tmp/` 下创建时间超过 24 小时的孤立临时目录；
     - 对比磁盘 `books/`、`covers/`、`apks/` 目录与数据库有效路径，将无引用的孤儿文件移入清理名单或直接回收。
   - Web 后台实时调用 Java `Files.getFileStore(storagePath)` 监控 ECS 磁盘总容量、已用空间与可用空间，使用率 `>= 80%` 触发醒目预警，并提供「立即扫描清理」按钮。
4. **App 端本地同步回收**：
   - 每次拉取书架/书库时，若发现手机本地 Room 索引中某本书在云端已不存在，将本地状态标为 `CLOUD_DELETED`，温和提示用户一键清理本地文件（若用户尚未读完，允许先看本地副本，读完再删）。

---

### 3.4 无域名公网 IP 通信与平滑升级 HTTPS 方案

由于阿里云杭州节点目前暂无已备案域名，采用 **「两阶段平滑演进」** 设计，代码零返工：

1. **阶段一（当前：公网 IP 直接访问）**
   - **端口规划**：Nginx 对外监听一个自定义高位端口（如 `18080`，避开 80 端口的高频公网扫描与国内未备案拦截）；阿里云安全组**仅放行 `22`（建议限你常用 IP）和 `18080`**，严禁向公网暴露 MySQL `3306` 和 Spring Boot 内部端口 `8080`。
   - **安全加固**：
     - App 端在登录页支持填写/修改服务器地址（如 `http://你的ECS_IP:18080`），在 Android `network_security_config.xml` 中配置允许配置地址通信（或可选升级为**IP 自签名 TLS 证书**，App 内置信任自家自签公钥即可在无域名下实现全链路 HTTPS 加密，防公共 Wi-Fi 窃听）。
     - 后端开启登录接口失败次数限流（基于 Caffeine，单 IP 连续输错 5 次锁定 15 分钟），杜绝暴力破解。
2. **阶段二（未来购买并备案域名后，10 分钟无痛升级）**
   - Nginx 新增 80/443 配置并申请免费 Let's Encrypt 证书自动续期；
   - Android App 设置页把服务器地址改为 `https://book.yourdomain.com`（或后台发布新版 APK 默认切过去），**前后端业务代码一行不改**。

---

## 4. 阿里云 2核 2G 资源预算与宿主机目录规范

### 4.1 容器内存限额与预算（Docker Compose）

| 容器 | `mem_limit` 上限 | 常态预估占用 | 关键调优参数 |
| :--- | :--- | :--- | :--- |
| `homeread-nginx` | `128m` | ~30 MB | `sendfile on`, `gzip on`, `client_max_body_size 300m` |
| `homeread-server` | `900m` | ~600–700 MB | `JAVA_OPTS="-Xms256m -Xmx512m -XX:MaxMetaspaceSize=160m -XX:+UseG1GC"` |
| `homeread-mysql` | `450m` | ~220 MB | `innodb_buffer_pool_size=128M`, `performance_schema=OFF`, `max_connections=50` |
| 宿主机 Linux + Docker | — | ~300 MB | 宿主机配置 **2GB Swap 文件** 作为转码瞬时峰值安全垫 |
| **合计常态占用** | — | **~1.15–1.25 GB** | **日常剩余 ~800MB 物理内存，运行从容不卡死** |

### 4.2 宿主机数据持久化与备份目录

```text
/data/homeread/
├── mysql/                  # MySQL 8 数据目录（宿主机挂载，重建容器不丢数据）
├── storage/
│   ├── books/              # 上架的正式电子书（按 yyyyMM/bookUuid.epub|pdf 存放）
│   ├── covers/             # 压缩封面缩略图（<30KB，按 yyyyMM/bookUuid.jpg 存放）
│   ├── apks/               # 最新版 Android 安装包（仅保留当前最新版，旧版自动清理）
│   └── tmp/                # 上传暂存与转换工作区（单任务子目录，用完立即删除）
└── logs/                   # Nginx & Spring Boot 日志（配置按天轮转、最多保留 7 天防撑满磁盘）
```

---

## 5. 代码仓库规划（Monorepo）

将全部工程统一放在独立仓库目录 [d:\work\code\homeread](file:///d:/work/code/homeread) 下，方便统一版本管理与联调：

```text
d:\work\code\homeread\
├── docs/                   # 需求文档(PRD.md)、架构文档(ARCHITECTURE.md)、后续 DB 与 API 设计文档
├── homeread-server/        # Java 21 + Spring Boot 3 后端工程（含内嵌 KindleUnpack 转换脚本）
├── homeread-admin/         # Vue 3 + TypeScript + Element Plus 管理后台工程
├── homeread-android/       # Kotlin + Jetpack Compose Android 原生阅读 App 工程
└── deploy/                 # docker-compose.yml、Dockerfile、nginx.conf、my.cnf、ECS 初始化脚本
```

---

## 6. 架构风险与应对清单

| 潜在风险 | 应对方案 |
| :--- | :--- |
| 加密（DRM）电子书转换失败 | 转换器捕获 DRM 异常，立即清理 `tmp/` 目录并在后台返回“受 DRM 加密保护，需先在本地解除 DRM 后上传” |
| 某些奇葩排版的 MOBI/AZW3 用 `KindleUnpack` 解包异常 | 后端采用 `BookConverter` 策略接口解耦；如未来确有极少数复杂文件需求，可随时无缝新增转换器实现，零侵入业务代码 |
| PDF 自动切白边遇到纯白页或深色扫描页 | 边缘采样算法设置安全裁剪上限（如单边最多裁 25%）并缓存每页裁剪框，同时在阅读器提供「自动切白边开关」让用户一键切换 |
| 宿主机日志文件日积月累撑爆 40G 云盘 | Docker 配置 `json-file` 日志上限（`max-size: 20m, max-file: 3`），Spring Boot Logback 配置 7 天滚动清理且总上限 200MB |
