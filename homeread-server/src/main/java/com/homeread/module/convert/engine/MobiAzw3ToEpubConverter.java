package com.homeread.module.convert.engine;

import com.homeread.common.enums.BookFormat;
import com.homeread.config.HomeReadProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * MOBI / AZW3 (KF8) → 标准 EPUB 3 转换器：
 * 通过轻量 Python KindleUnpack 子进程无损解包（仅占 ~50MB 内存，退出即 100% 释放），
 * 再串联 EpubNormalizeConverter 统一元数据、压缩插图与生成 <30KB 封面。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MobiAzw3ToEpubConverter implements BookConverter {

    private final HomeReadProperties properties;
    private final EpubNormalizeConverter epubNormalizeConverter;

    @Override
    public boolean supports(BookFormat sourceFormat, BookFormat targetFormat) {
        return (sourceFormat == BookFormat.MOBI || sourceFormat == BookFormat.AZW3)
                && targetFormat == BookFormat.EPUB;
    }

    @Override
    public ConvertResult convert(Path sourceFile, Path workDir, String chapterRegex) throws Exception {
        Path scriptPath = Path.of(properties.getConvert().getKindleUnpackScript());
        if (!Files.isRegularFile(scriptPath)) {
            throw new IllegalStateException(
                    "未检测到 KindleUnpack 转换脚本（" + scriptPath + "），请参考 homeread-server/tools/README.md 安装或在 Docker 部署环境下运行"
            );
        }

        Path unpackOutDir = workDir.resolve("unpacked");
        Files.createDirectories(unpackOutDir);

        List<String> command = buildCommand(scriptPath, sourceFile, unpackOutDir);
        log.info("Executing KindleUnpack: {}", String.join(" ", command));

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);
        Process process = pb.start();

        StringBuilder outputLog = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (outputLog.length() < 4000) {
                    outputLog.append(line).append('\n');
                }
            }
        }

        int timeoutSec = properties.getConvert().getTimeoutSeconds();
        boolean finished = process.waitFor(timeoutSec, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new IllegalStateException("KindleUnpack 转换超时（超过 " + timeoutSec + " 秒），已自动终止以保护内存");
        }

        String logText = outputLog.toString();
        if (logText.toLowerCase(Locale.ROOT).contains("drm") || logText.contains("encrypted")) {
            throw new IllegalStateException("该 Kindle 电子书受 DRM 加密保护，暂不支持解析，请先解除 DRM 后上传");
        }
        if (process.exitValue() != 0) {
            throw new IllegalStateException("KindleUnpack 解包失败 (exit=" + process.exitValue() + "): " + truncate(logText, 400));
        }

        Path unpackedEpub = findBestUnpackedEpub(unpackOutDir);
        if (unpackedEpub == null) {
            throw new IllegalStateException("KindleUnpack 未生成有效 EPUB 文件: " + truncate(logText, 300));
        }

        Path normalizeDir = workDir.resolve("normalized");
        Files.createDirectories(normalizeDir);
        return epubNormalizeConverter.convert(unpackedEpub, normalizeDir, null);
    }

    private List<String> buildCommand(Path scriptPath, Path sourceFile, Path outDir) {
        List<String> cmd = new ArrayList<>();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("linux")) {
            // Linux ECS 上降权运行，防止转码抢占阅读 API 的 CPU
            cmd.add("nice");
            cmd.add("-n");
            cmd.add("10");
        }
        cmd.add(properties.getConvert().getPythonBin());
        cmd.add(scriptPath.toAbsolutePath().toString());
        cmd.add("-i"); // 拆分组合格式，优先生成干净的 EPUB
        cmd.add(sourceFile.toAbsolutePath().toString());
        cmd.add(outDir.toAbsolutePath().toString());
        return cmd;
    }

    /**
     * 优先选择 mobi8 (KF8/AZW3) 生成的高质量 EPUB，其次回退到 mobi7 生成的 EPUB。
     */
    private Path findBestUnpackedEpub(Path unpackOutDir) throws Exception {
        try (Stream<Path> walk = Files.walk(unpackOutDir)) {
            return walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".epub"))
                    .min(Comparator.comparingInt(p -> {
                        String s = p.toString().toLowerCase(Locale.ROOT);
                        if (s.contains("mobi8")) return 0;
                        if (s.contains("mobi7")) return 1;
                        return 2;
                    }))
                    .orElse(null);
        }
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
