# 家阅（HomeRead）— 家庭私享多格式电子书阅读平台

面向自己与家人的轻量私享电子书管理与阅读系统，全套部署于阿里云 ECS（2核 2G，1~5Mbps 带宽）。

## 项目文档
- 需求规格说明书：[docs/PRD.md](docs/PRD.md)
- 技术选型与架构设计：[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)

## 目录结构

```text
.
├── docs/                # 需求文档与架构设计文档
├── homeread-server/     # Java 21 + Spring Boot 3.4 后端服务（MyBatis-Plus + MySQL 8 + Flyway）
├── homeread-admin/      # Vue 3 + TypeScript + Element Plus 管理员 Web 后台
├── homeread-android/    # Kotlin + Jetpack Compose Android 原生阅读 App（Readium 3.1 + PDF 自动切白边）
├── .github/workflows/   # GitHub Actions 云端自动打包 Android APK
└── deploy/              # MySQL 2G 调优、ECS 初始化脚本与（阶段六）完整 Docker Compose 部署套件
```

## 本地快速启动（开发环境）

### 1. 准备 MySQL 8 数据库
创建一个本地数据库（表结构由 Flyway 启动时自动初始化）：
```sql
CREATE DATABASE IF NOT EXISTS homeread DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

### 2. 启动 Java 后端（`homeread-server`）
环境要求：**JDK 21**（若本机使用 JDK 17，可将 `pom.xml` 中 `<java.version>` 改为 `17`）、**Maven 3.9+**。
```bash
cd homeread-server
mvn spring-boot:run
```
- 后端默认端口：`8080`
- Swagger API 文档：`http://localhost:8080/swagger-ui.html`
- 首次启动自动初始化管理员账号：`admin` / `HomeRead@2025`（可在 `application-dev.yml` 修改）

### 3. 启动 Vue 管理后台（`homeread-admin`）
环境要求：**Node.js 20+**。
```bash
cd homeread-admin
npm install
npm run dev
```
- 管理后台地址：`http://localhost:5173/admin/`（`/api` 请求自动代理到 `http://localhost:8080`）
