package com.homeread.module.convert.engine;

import com.homeread.common.enums.BookFormat;
import com.homeread.module.storage.service.CoverImageHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mozilla.universalchardet.UniversalDetector;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 纯 Java TXT → 标准 EPUB 3 转换器：
 * 自动探测中文编码（UTF-8 / GB18030 / GBK / UTF-16），智能正则分章，无章节自动按字数分段。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TxtToEpubConverter implements BookConverter {

    private static final String DEFAULT_CHAPTER_REGEX =
            "^(?:第[零一二三四五六七八九十百千万两0-9]{1,8}[章节回卷集部篇]|序[章言]?|前言|引子|楔子|尾声|后记|番外|Chapter\\s+\\d+|CHAPTER\\s+\\d+).*$";
    private static final int VIRTUAL_CHAPTER_MAX_CHARS = 4500;

    private final CoverImageHelper coverImageHelper;

    @Override
    public boolean supports(BookFormat sourceFormat, BookFormat targetFormat) {
        return sourceFormat == BookFormat.TXT && targetFormat == BookFormat.EPUB;
    }

    @Override
    public ConvertResult convert(Path sourceFile, Path workDir, String chapterRegex) throws Exception {
        Charset charset = detectCharset(sourceFile);
        log.info("Detected TXT charset={} for {}", charset.name(), sourceFile.getFileName());

        String regex = (chapterRegex != null && !chapterRegex.isBlank()) ? chapterRegex.trim() : DEFAULT_CHAPTER_REGEX;
        Pattern chapterPattern = Pattern.compile(regex);

        List<EpubBuilder.Chapter> chapters = new ArrayList<>();
        String currentTitle = "正文";
        List<String> currentParas = new ArrayList<>();
        int totalWords = 0;

        try (BufferedReader reader = Files.newBufferedReader(sourceFile, charset)) {
            String rawLine;
            boolean firstLine = true;
            while ((rawLine = reader.readLine()) != null) {
                if (firstLine && rawLine.startsWith("\uFEFF")) {
                    rawLine = rawLine.substring(1);
                }
                firstLine = false;
                String line = rawLine.trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (line.length() <= 60 && chapterPattern.matcher(line).matches()) {
                    if (!currentParas.isEmpty()) {
                        chapters.add(new EpubBuilder.Chapter(currentTitle, currentParas));
                    }
                    currentTitle = line;
                    currentParas = new ArrayList<>();
                } else {
                    currentParas.add(line);
                    totalWords += line.length();
                }
            }
        }
        if (!currentParas.isEmpty()) {
            chapters.add(new EpubBuilder.Chapter(currentTitle, currentParas));
        }

        if (chapters.isEmpty()) {
            throw new IllegalArgumentException("TXT 文件内容为空，无法生成电子书");
        }

        // 若未检测到有效章节（仅 1 章且字数较长），按字数切分虚拟章节，防止阅读器单章过大卡顿
        if (chapters.size() == 1 && totalWords > VIRTUAL_CHAPTER_MAX_CHARS) {
            chapters = splitIntoVirtualChapters(chapters.get(0).getParagraphs());
        }

        String baseTitle = stripExtension(sourceFile.getFileName().toString());
        Path coverFile = workDir.resolve("cover.jpg");
        coverImageHelper.generateFallbackCover(baseTitle, "", "TXT→EPUB", coverFile);

        Path outputEpub = workDir.resolve("output.epub");
        EpubBuilder.build(outputEpub, baseTitle, "", "zh-CN", coverFile, chapters);

        return ConvertResult.builder()
                .targetFormat(BookFormat.EPUB)
                .outputBookFile(outputEpub)
                .outputCoverFile(coverFile)
                .title(baseTitle)
                .author("")
                .language("zh-CN")
                .pageCount(chapters.size())
                .wordCount(totalWords)
                .build();
    }

    private List<EpubBuilder.Chapter> splitIntoVirtualChapters(List<String> paragraphs) {
        List<EpubBuilder.Chapter> result = new ArrayList<>();
        List<String> batch = new ArrayList<>();
        int charCount = 0;
        int section = 1;
        for (String p : paragraphs) {
            batch.add(p);
            charCount += p.length();
            if (charCount >= VIRTUAL_CHAPTER_MAX_CHARS) {
                result.add(new EpubBuilder.Chapter("第 " + section + " 节", batch));
                batch = new ArrayList<>();
                charCount = 0;
                section++;
            }
        }
        if (!batch.isEmpty()) {
            result.add(new EpubBuilder.Chapter("第 " + section + " 节", batch));
        }
        return result;
    }

    private Charset detectCharset(Path file) throws IOException {
        UniversalDetector detector = new UniversalDetector(null);
        byte[] buf = new byte[8192];
        try (InputStream in = Files.newInputStream(file)) {
            int nread;
            int totalRead = 0;
            while ((nread = in.read(buf)) > 0 && !detector.isDone() && totalRead < 512 * 1024) {
                detector.handleData(buf, 0, nread);
                totalRead += nread;
            }
        }
        detector.dataEnd();
        String encoding = detector.getDetectedCharset();
        detector.reset();

        if (encoding == null || encoding.isBlank()) {
            return StandardCharsets.UTF_8;
        }
        String upper = encoding.toUpperCase();
        if (upper.startsWith("GB") || upper.contains("HZ-GB")) {
            return Charset.forName("GB18030");
        }
        try {
            return Charset.forName(encoding);
        } catch (Exception ex) {
            return StandardCharsets.UTF_8;
        }
    }

    private String stripExtension(String fileName) {
        int idx = fileName.lastIndexOf('.');
        return idx > 0 ? fileName.substring(0, idx) : fileName;
    }
}
