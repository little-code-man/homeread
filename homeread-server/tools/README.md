# 轻量 Kindle 格式解包工具（KindleUnpack）配置说明

`homeread-server` 使用轻量级开源 Python 工具 **KindleUnpack**（仅约 1MB 磁盘、转换时约 50MB 内存、退出即释放）将 `MOBI / AZW3 (KF8)` 无损转换为标准 EPUB 3。

## 1. 生产环境（Docker 部署）
阶段六的 `deploy/` Dockerfile 会自动拉取官方 KindleUnpack 至 `/opt/homeread/tools/kindleunpack.py`，无需手动配置。

## 2. 本地 Windows / Mac 开发测试
若需在本机联调 `MOBI / AZW3` 上传转换：
1. 确保本机已安装 Python 3（`python --version`）。
2. 克隆官方仓库到本地任意目录（例如 `homeread-server/tools/KindleUnpack`）：
   ```bash
   git clone --depth 1 https://github.com/kevinhendricks/KindleUnpack.git homeread-server/tools/KindleUnpack
   ```
3. 在 `application-dev.yml` 或环境变量中配置：
   ```yaml
   homeread:
     convert:
       python-bin: python
       kindle-unpack-script: ./tools/KindleUnpack/lib/kindleunpack.py
   ```
> 注：`TXT`、`EPUB`、`PDF` 的解析与转换均为 **100% 纯 Java 实现**，不依赖 Python 与 KindleUnpack，开箱即用。
