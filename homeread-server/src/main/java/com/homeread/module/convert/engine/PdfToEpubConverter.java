package com.homeread.module.convert.engine;

import com.homeread.common.enums.BookFormat;
import com.homeread.module.storage.service.CoverImageHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 纯文字 PDF 手动重排转标准 EPUB 3 转换器（由管理员在后台按需触发）：
 * 逐页流式提取文本，智能合并软换行；若检测到纯扫描图片版 PDF 则明确提示保留原版阅读。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PdfToEpubConverter implements BookConverter {

    private static final int PAGES_PER_SECTION = 10;
    private static final int MIN_VALID_TEXT_CHARS = 50;

    private final CoverImageHelper coverImageHelper;

    @Override
    public boolean supports(BookFormat sourceFormat, BookFormat targetFormat) {
        return sourceFormat == BookFormat.PDF && targetFormat == BookFormat.EPUB;
    }

    @Override
    public ConvertResult convert(Path sourceFile, Path workDir, String chapterRegex) throws Exception {
        Path coverFile = workDir.resolve("cover.jpg");
        Path outputEpub = workDir.resolve("output.epub");

        String title = "";
        String author = "";
        List<EpubBuilder.Chapter> chapters = new ArrayList<>();
        int totalWords = 0;

        try (PDDocument document = Loader.loadPDF(sourceFile.toFile())) {
            PDDocumentInformation info = document.getDocumentInformation();
            if (info != null) {
                title = info.getTitle() != null ? info.getTitle().trim() : "";
                author = info.getAuthor() != null ? info.getAuthor().trim() : "";
            }
            int pageCount = document.getNumberOfPages();
            if (pageCount <= 0) {
                throw new IllegalStateException("PDF 页数为 0，无法转换");
            }

            // 封面渲染
            try {
                BufferedImage firstPage = new PDFRenderer(document).renderImageWithDPI(0, 120f);
                coverImageHelper.compressBufferedImageToCover(firstPage, coverFile);
            } catch (Exception ex) {
                coverImageHelper.generateFallbackCover(title, author, "PDF→EPUB", coverFile);
            }

            // 逐页流式抽取文本（低内存占用）
            PDFTextStripper stripper = new PDFTextStripper();
            List<String> sectionParas = new ArrayList<>();
            int sectionStartPage = 1;

            for (int page = 1; page <= pageCount; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String pageText = stripper.getText(document);
                List<String> pageParas = normalizeParagraphs(pageText);
                for (String p : pageParas) {
                    sectionParas.add(p);
                    totalWords += p.length();
                }

                boolean isSectionEnd = (page % PAGES_PER_SECTION == 0) || (page == pageCount);
                if (isSectionEnd && !sectionParas.isEmpty()) {
                    String sectionTitle = sectionStartPage == page
                            ? String.format("第 %d 页", sectionStartPage)
                            : String.format("第 %d - %d 页", sectionStartPage, page);
                    chapters.add(new EpubBuilder.Chapter(sectionTitle, sectionParas));
                    sectionParas = new ArrayList<>();
                    sectionStartPage = page + 1;
                }
            }
        } catch (InvalidPasswordException ex) {
            throw new IllegalStateException("该 PDF 受密码加密保护，无法转换", ex);
        }

        if (totalWords < MIN_VALID_TEXT_CHARS || chapters.isEmpty()) {
            throw new IllegalStateException("该 PDF 几乎未提取到文本（可能为纯扫描图片版），建议保留原版 PDF 并在 App 开启自动切白边阅读");
        }

        EpubBuilder.build(outputEpub, title, author, "zh-CN", coverFile, chapters);

        return ConvertResult.builder()
                .targetFormat(BookFormat.EPUB)
                .outputBookFile(outputEpub)
                .outputCoverFile(coverFile)
                .title(title)
                .author(author)
                .language("zh-CN")
                .pageCount(chapters.size())
                .wordCount(totalWords)
                .build();
    }

    /**
     * 简单合并 PDF 断行：句末非标点且非空行时合并为连续段落，提升手机流式阅读观感。
     */
    private List<String> normalizeParagraphs(String rawText) {
        List<String> result = new ArrayList<>();
        if (rawText == null || rawText.isBlank()) {
            return result;
        }
        String[] lines = rawText.replace("\r\n", "\n").split("\n");
        StringBuilder buffer = new StringBuilder();
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                if (!buffer.isEmpty()) {
                    result.add(buffer.toString());
                    buffer.setLength(0);
                }
                continue;
            }
            // 跳过纯数字页码行
            if (line.matches("^[-—\\s]*\\d{1,4}[-—\\s]*$")) {
                continue;
            }
            if (!buffer.isEmpty()) {
                char lastChar = buffer.charAt(buffer.length() - 1);
                if (isAsciiWordChar(lastChar) && isAsciiWordChar(line.charAt(0))) {
                    buffer.append(' ');
                }
            }
            buffer.append(line);
            char tail = line.charAt(line.length() - 1);
            if ("。！？…\"”’」.!?".indexOf(tail) >= 0) {
                result.add(buffer.toString());
                buffer.setLength(0);
            }
        }
        if (!buffer.isEmpty()) {
            result.add(buffer.toString());
        }
        return result;
    }

    private boolean isAsciiWordChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
    }
}
