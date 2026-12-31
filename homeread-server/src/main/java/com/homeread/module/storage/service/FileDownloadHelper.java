package com.homeread.module.storage.service;

import com.homeread.common.api.ErrorCode;
import com.homeread.common.exception.BusinessException;
import com.homeread.config.HomeReadProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 统一文件分发助手：
 * - 生产环境（Nginx）：返回 X-Accel-Redirect，由 Nginx 内核 sendfile 零拷贝发送并支持 HTTP 206 断点续传；
 * - 本地开发环境：使用 StreamingResponseBody + 标准 Content-Range 原生支持任意 MIME 类型的 HTTP 206 断点续传。
 */
@Component
@RequiredArgsConstructor
public class FileDownloadHelper {

    private static final long MAX_RANGE_CHUNK_BYTES = 2 * 1024 * 1024; // 单次 Range 块上限 2MB

    private final HomeReadProperties properties;
    private final StorageLifecycleService storageService;

    public ResponseEntity<StreamingResponseBody> buildDownloadResponse(
            String relativePath,
            String downloadFileName,
            MediaType mediaType,
            boolean inlineCache,
            HttpHeaders requestHeaders) {

        Path filePath = storageService.resolveSafe(relativePath);
        if (!Files.isRegularFile(filePath)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "物理文件不存在或已被回收");
        }

        HttpHeaders responseHeaders = new HttpHeaders();
        responseHeaders.setContentType(mediaType);
        responseHeaders.set(HttpHeaders.ACCEPT_RANGES, "bytes");

        if (inlineCache) {
            responseHeaders.setCacheControl(CacheControl.maxAge(30, TimeUnit.DAYS).cachePublic());
        } else {
            responseHeaders.setContentDisposition(
                    ContentDisposition.attachment()
                            .filename(downloadFileName, StandardCharsets.UTF_8)
                            .build()
            );
            responseHeaders.setCacheControl(CacheControl.noCache());
        }

        if (properties.getStorage().isUseNginxAccel()) {
            String normalizedRel = relativePath.startsWith("/") ? relativePath.substring(1) : relativePath;
            String accelPath = properties.getStorage().getNginxAccelPrefix() + "/" + normalizedRel;
            responseHeaders.set("X-Accel-Redirect", accelPath);
            return ResponseEntity.ok().headers(responseHeaders).build();
        }

        try {
            long totalLength = Files.size(filePath);
            List<HttpRange> ranges = requestHeaders != null ? requestHeaders.getRange() : List.of();

            if (!ranges.isEmpty() && totalLength > 0) {
                HttpRange range = ranges.get(0);
                long start = range.getRangeStart(totalLength);
                long requestedEnd = range.getRangeEnd(totalLength);
                long length = Math.min(MAX_RANGE_CHUNK_BYTES, requestedEnd - start + 1);
                long end = start + length - 1;

                responseHeaders.setContentLength(length);
                responseHeaders.set(HttpHeaders.CONTENT_RANGE, String.format("bytes %d-%d/%d", start, end, totalLength));

                StreamingResponseBody body = outputStream -> streamSlice(filePath, start, length, outputStream);
                return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                        .headers(responseHeaders)
                        .body(body);
            }

            responseHeaders.setContentLength(totalLength);
            StreamingResponseBody body = outputStream -> streamSlice(filePath, 0, totalLength, outputStream);
            return ResponseEntity.ok()
                    .headers(responseHeaders)
                    .body(body);
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.STORAGE_ERROR, "读取文件失败", ex);
        }
    }

    private void streamSlice(Path filePath, long offset, long length, java.io.OutputStream out) throws IOException {
        try (InputStream in = Files.newInputStream(filePath)) {
            if (offset > 0) {
                in.skipNBytes(offset);
            }
            byte[] buffer = new byte[8192];
            long remaining = length;
            while (remaining > 0) {
                int toRead = (int) Math.min(buffer.length, remaining);
                int read = in.read(buffer, 0, toRead);
                if (read == -1) {
                    break;
                }
                out.write(buffer, 0, read);
                remaining -= read;
            }
            out.flush();
        }
    }
}
