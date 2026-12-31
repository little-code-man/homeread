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
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * PDF 保真模式处理器（默认模式）：
 * 使用 PDFBox 3 流式提取标题、作者、页数，并将第 1 页渲染压缩为 <30KB 封面缩略图。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PdfAnalyzeProcessor implements BookConverter {

    private final CoverImageHelper coverImageHelper;

    @Override
    public boolean supports(BookFormat sourceFormat, BookFormat targetFormat) {
        return sourceFormat == BookFormat.PDF && targetFormat == BookFormat.PDF;
    }

    @Override
    public ConvertResult convert(Path sourceFile, Path workDir, String chapterRegex) throws Exception {
        Path coverFile = workDir.resolve("cover.jpg");
        Path outputPdf = workDir.resolve("output.pdf");

        String title = "";
        String author = "";
        int pageCount;

        try (PDDocument document = Loader.loadPDF(sourceFile.toFile())) {
            PDDocumentInformation info = document.getDocumentInformation();
            if (info != null) {
                title = info.getTitle() != null ? info.getTitle().trim() : "";
                author = info.getAuthor() != null ? info.getAuthor().trim() : "";
            }
            pageCount = document.getNumberOfPages();
            if (pageCount > 0) {
                try {
                    PDFRenderer renderer = new PDFRenderer(document);
                    BufferedImage firstPage = renderer.renderImageWithDPI(0, 120f);
                    coverImageHelper.compressBufferedImageToCover(firstPage, coverFile);
                } catch (Exception ex) {
                    log.warn("Failed rendering PDF first page cover, falling back: {}", ex.getMessage());
                    coverImageHelper.generateFallbackCover(title, author, "PDF", coverFile);
                }
            } else {
                coverImageHelper.generateFallbackCover(title, author, "PDF", coverFile);
            }
        } catch (InvalidPasswordException ex) {
            throw new IllegalStateException("该 PDF 受密码加密保护，请先解除密码后再上传", ex);
        }

        Files.copy(sourceFile, outputPdf, StandardCopyOption.REPLACE_EXISTING);

        return ConvertResult.builder()
                .targetFormat(BookFormat.PDF)
                .outputBookFile(outputPdf)
                .outputCoverFile(coverFile)
                .title(title)
                .author(author)
                .language("zh-CN")
                .pageCount(pageCount)
                .wordCount(0)
                .build();
    }
}
