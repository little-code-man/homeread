# 家阅 HomeRead — Android 原生阅读客户端

基于 **Kotlin + Jetpack Compose + Material 3 + Readium Kotlin Toolkit 3.1.2 + PDFBox-Android** 构建的家庭私享电子书阅读 App。

## 核心特性
- **离线优先**：支持 HTTP 206 Range 断点续传缓存电子书至本地，无网/地铁 0 延迟翻页。
- **极致 EPUB 3 阅读器（Readium 3.1.2）**：
  - 5 套护眼主题（经典纯白、暖黄纸质、淡绿护眼、暖灰柔光、OLED 纯黑）；
  - 字号、行距、页边距、对齐方式、字体族、分页/上下滚动自由切换；
  - 物理音量键翻页、独立亮度滑动调节、防自动息屏；
  - 多级目录抽屉（支持正序/倒序）、个人书签、**书内全文搜索**（命中上下文一键精准跳转）。
- **PDF 原版保真阅读器**：
  - 原生 `PdfRenderer` 高清渲染 + **自动切白边**像素裁剪放大正文 + 夜间护眼反色滤镜；
  - `PDFBox-Android` 本地解析 PDF 目录大纲与**文字版 PDF 全书搜索**。
- **全链路云同步与手机空间回收**：
  - 进度、书架、书签、阅读排版偏好跨设备自动静默同步；
  - 自动感知云端管理员删书（`/api/shelf/sync-check`），支持读完自动清理或一键释放手机本地缓存；
  - 应用内检测并一键安装管理员在后台发布的新版 `.apk`（含 SHA-256 校验）。

## 构建 APK 方式

### 方式一：GitHub Actions 云端自动打包（免本地装 Android Studio）
将代码推送到 GitHub 后，进入仓库 **Actions → Build Android APK**，等待约 2 分钟即可在 Artifacts 下载 `homeread-debug-apk` 安装到 Android 手机。

### 方式二：本机 Android Studio 构建
使用 Android Studio 打开 `homeread-android` 目录，等待 Gradle Sync 完成后点击 **Build → Build APK(s)** 或直接连接手机运行。
