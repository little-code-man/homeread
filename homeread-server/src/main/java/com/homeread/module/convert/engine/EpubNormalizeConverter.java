package com.homeread.module.convert.engine;

import com.homeread.common.enums.BookFormat;
import com.homeread.module.storage.service.CoverImageHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * 纯 Java EPUB 清洗与轻量化处理器：
 * 1. 检测 DRM 加密并给出友好提示；
 * 2. 提取元数据（书名/作者/简介/语言）与轻量化 <30KB 封面缩略图；
 * 3. 重打包标准 EPUB（保证 mimetype 首个无压缩）并压缩超大内嵌插图，适配 1~5Mbps 带宽。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EpubNormalizeConverter implements BookConverter {

    private final CoverImageHelper coverImageHelper;

    @Override
    public boolean supports(BookFormat sourceFormat, BookFormat targetFormat) {
        return sourceFormat == BookFormat.EPUB && targetFormat == BookFormat.EPUB;
    }

    @Override
    public ConvertResult convert(Path sourceFile, Path workDir, String chapterRegex) throws Exception {
        String title = "";
        String author = "";
        String description = "";
        String language = "zh-CN";
        String coverEntryPath = null;
        int spineCount = 0;
        int wordCount = 0;

        Path coverFile = workDir.resolve("cover.jpg");
        Path outputEpub = workDir.resolve("output.epub");

        try (ZipFile zip = new ZipFile(sourceFile.toFile(), StandardCharsets.UTF_8)) {
            checkDrm(zip);

            String opfPath = locateOpfPath(zip);
            if (opfPath != null) {
                ZipEntry opfEntry = zip.getEntry(opfPath);
                if (opfEntry != null) {
                    String opfXml = readEntryAsString(zip, opfEntry);
                    Document opfDoc = Jsoup.parse(opfXml, "", Parser.xmlParser());
                    title = firstText(opfDoc, "dc|title, title");
                    author = firstText(opfDoc, "dc|creator, creator");
                    description = firstText(opfDoc, "dc|description, description");
                    String lang = firstText(opfDoc, "dc|language, language");
                    if (!lang.isBlank()) {
                        language = lang;
                    }
                    spineCount = opfDoc.select("spine > itemref").size();
                    coverEntryPath = resolveCoverEntryPath(opfDoc, opfPath);
                }
            }

            // 提取或生成 <30KB 封面
            boolean coverExtracted = false;
            if (coverEntryPath != null) {
                ZipEntry coverEntry = findEntryFlexible(zip, coverEntryPath);
                if (coverEntry != null) {
                    try (InputStream in = zip.getInputStream(coverEntry)) {
                        coverImageHelper.compressToCover(in, coverFile);
                        coverExtracted = true;
                    } catch (Exception ex) {
                        log.warn("Failed compressing extracted EPUB cover {}: {}", coverEntryPath, ex.getMessage());
                    }
                }
            }
            if (!coverExtracted) {
                coverImageHelper.generateFallbackCover(title, author, "EPUB", coverFile);
            }

            // 重打包并压缩超大内嵌图片，同时估算字数
            try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(outputEpub), StandardCharsets.UTF_8)) {
                EpubBuilder.writeStoredEntry(zos, "mimetype", "application/epub+zip".getBytes(StandardCharsets.US_ASCII));

                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    String name = entry.getName();
                    if (entry.isDirectory() || "mimetype".equals(name)) {
                        continue;
                    }
                    byte[] bytes = readEntryBytes(zip, entry);
                    String lower = name.toLowerCase(Locale.ROOT);
                    if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png")) {
                        String ext = lower.endsWith(".png") ? "png" : "jpg";
                        bytes = coverImageHelper.compressEpubEmbeddedImage(bytes, ext);
                    } else if (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")) {
                        String text = Jsoup.parse(new String(bytes, StandardCharsets.UTF_8)).text();
                        wordCount += text.length();
                    }
                    ZipEntry outEntry = new ZipEntry(name);
                    zos.putNextEntry(outEntry);
                    zos.write(bytes);
                    zos.closeEntry();
                }
            }
        }

        return ConvertResult.builder()
                .targetFormat(BookFormat.EPUB)
                .outputBookFile(outputEpub)
                .outputCoverFile(coverFile)
                .title(title)
                .author(author)
                .description(description)
                .language(language)
                .pageCount(Math.max(1, spineCount))
                .wordCount(wordCount)
                .build();
    }

    private void checkDrm(ZipFile zip) throws IOException {
        ZipEntry encEntry = zip.getEntry("META-INF/encryption.xml");
        if (encEntry == null) {
            return;
        }
        String xml = readEntryAsString(zip, encEntry);
        Document doc = Jsoup.parse(xml, "", Parser.xmlParser());
        for (Element ref : doc.select("CipherReference")) {
            String uri = ref.attr("URI").toLowerCase(Locale.ROOT);
            // 仅字体混淆不算内容 DRM；若正文 XHTML 加密则判定受 DRM 保护
            if (uri.endsWith(".xhtml") || uri.endsWith(".html") || uri.endsWith(".htm")) {
                throw new IllegalStateException("该电子书受 DRM 加密保护，暂不支持解析，请先解除 DRM 后上传");
            }
        }
    }

    private String locateOpfPath(ZipFile zip) throws IOException {
        ZipEntry container = zip.getEntry("META-INF/container.xml");
        if (container != null) {
            Document doc = Jsoup.parse(readEntryAsString(zip, container), "", Parser.xmlParser());
            Element rootfile = doc.selectFirst("rootfile[full-path]");
            if (rootfile != null) {
                return rootfile.attr("full-path");
            }
        }
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry e = entries.nextElement();
            if (e.getName().toLowerCase(Locale.ROOT).endsWith(".opf")) {
                return e.getName();
            }
        }
        return null;
    }

    private String resolveCoverEntryPath(Document opfDoc, String opfPath) {
        String opfDir = "";
        int slash = opfPath.lastIndexOf('/');
        if (slash >= 0) {
            opfDir = opfPath.substring(0, slash + 1);
        }

        // EPUB 3: properties="cover-image"
        Element item = opfDoc.selectFirst("manifest > item[properties~=cover-image]");
        if (item == null) {
            // EPUB 2: <meta name="cover" content="cover-id"/>
            Element meta = opfDoc.selectFirst("metadata > meta[name=cover]");
            if (meta != null) {
                String coverId = meta.attr("content");
                if (!coverId.isBlank()) {
                    for (Element candidate : opfDoc.select("manifest > item")) {
                        if (coverId.equals(candidate.attr("id"))) {
                            item = candidate;
                            break;
                        }
                    }
                }
            }
        }
        if (item == null) {
            // 兜底匹配 id 或 href 含 cover 的图片项
            for (Element candidate : opfDoc.select("manifest > item[media-type^=image/]")) {
                String id = candidate.attr("id").toLowerCase(Locale.ROOT);
                String href = candidate.attr("href").toLowerCase(Locale.ROOT);
                if (id.contains("cover") || href.contains("cover")) {
                    item = candidate;
                    break;
                }
            }
        }
        if (item == null) {
            return null;
        }
        String href = URLDecoder.decode(item.attr("href"), StandardCharsets.UTF_8);
        return normalizeZipPath(opfDir + href);
    }

    private String normalizeZipPath(String raw) {
        String p = raw.replace('\\', '/');
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        return Path.of(p).normalize().toString().replace('\\', '/');
    }

    private ZipEntry findEntryFlexible(ZipFile zip, String entryPath) {
        ZipEntry direct = zip.getEntry(entryPath);
        if (direct != null) {
            return direct;
        }
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry e = entries.nextElement();
            if (e.getName().equalsIgnoreCase(entryPath)) {
                return e;
            }
        }
        return null;
    }

    private String firstText(Document doc, String selector) {
        Element el = doc.selectFirst(selector);
        return el != null ? el.text().trim() : "";
    }

    private String readEntryAsString(ZipFile zip, ZipEntry entry) throws IOException {
        return new String(readEntryBytes(zip, entry), StandardCharsets.UTF_8);
    }

    private byte[] readEntryBytes(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            return in.readAllBytes();
        }
    }
}
