package com.homeread.module.convert.engine;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 纯 Java 标准 EPUB 3.0 打包器（同时生成 EPUB 2 toc.ncx 兼容旧阅读器）。
 * 严格遵循 EPUB 规范：mimetype 为首个条目且采用 STORED 无压缩写入。
 */
public final class EpubBuilder {

    private EpubBuilder() {
    }

    @Data
    @AllArgsConstructor
    public static class Chapter {
        private String title;
        private List<String> paragraphs;
    }

    public static void build(
            Path outputEpub,
            String title,
            String author,
            String language,
            Path coverJpg,
            List<Chapter> chapters) throws IOException {

        Files.createDirectories(outputEpub.getParent());
        String bookUuid = "urn:uuid:" + UUID.randomUUID();
        String safeTitle = (title == null || title.isBlank()) ? "未命名电子书" : title.trim();
        String safeAuthor = (author == null || author.isBlank()) ? "佚名" : author.trim();
        String safeLang = (language == null || language.isBlank()) ? "zh-CN" : language.trim();
        boolean hasCover = coverJpg != null && Files.isRegularFile(coverJpg);

        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(outputEpub), StandardCharsets.UTF_8)) {
            // 1. mimetype 必须第一个写入且不可压缩 (STORED)
            writeStoredEntry(zos, "mimetype", "application/epub+zip".getBytes(StandardCharsets.US_ASCII));

            // 2. META-INF/container.xml
            writeUtf8Entry(zos, "META-INF/container.xml", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                    """);

            // 3. 统一简洁阅读样式表（充分尊重阅读器端字号/行距/字体/主题覆盖）
            writeUtf8Entry(zos, "OEBPS/styles/main.css", """
                    body {
                      line-height: 1.75;
                      margin: 0;
                      padding: 0;
                    }
                    h1.chapter-title {
                      font-size: 1.35em;
                      font-weight: 600;
                      margin: 0.8em 0 1.2em 0;
                      line-height: 1.4;
                    }
                    p {
                      text-indent: 2em;
                      margin: 0.65em 0;
                      text-align: justify;
                    }
                    """);

            // 4. 可选封面图片
            if (hasCover) {
                writeBytesEntry(zos, "OEBPS/images/cover.jpg", Files.readAllBytes(coverJpg));
            }

            // 5. 章节 XHTML 文件
            for (int i = 0; i < chapters.size(); i++) {
                Chapter ch = chapters.get(i);
                String fileName = chapterFileName(i);
                writeUtf8Entry(zos, "OEBPS/chapters/" + fileName, buildChapterXhtml(ch));
            }

            // 6. EPUB 3 导航文档 nav.xhtml
            writeUtf8Entry(zos, "OEBPS/nav.xhtml", buildNavXhtml(safeTitle, chapters));

            // 7. EPUB 2 兼容目录 toc.ncx
            writeUtf8Entry(zos, "OEBPS/toc.ncx", buildTocNcx(bookUuid, safeTitle, chapters));

            // 8. 包描述文件 content.opf
            writeUtf8Entry(zos, "OEBPS/content.opf",
                    buildContentOpf(bookUuid, safeTitle, safeAuthor, safeLang, hasCover, chapters));
        }
    }

    private static String chapterFileName(int index) {
        return String.format("ch%04d.xhtml", index + 1);
    }

    private static String buildChapterXhtml(Chapter ch) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("""
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE html>
                <html xmlns="http://www.w3.org/1999/xhtml" xml:lang="zh-CN">
                <head>
                  <meta charset="UTF-8"/>
                  <title>""").append(escapeXml(ch.getTitle())).append("""
                </title>
                  <link rel="stylesheet" type="text/css" href="../styles/main.css"/>
                </head>
                <body>
                  <h1 class="chapter-title">""").append(escapeXml(ch.getTitle())).append("</h1>\n");
        for (String p : ch.getParagraphs()) {
            if (p != null && !p.isBlank()) {
                sb.append("  <p>").append(escapeXml(p.trim())).append("</p>\n");
            }
        }
        sb.append("</body>\n</html>\n");
        return sb.toString();
    }

    private static String buildNavXhtml(String title, List<Chapter> chapters) {
        StringBuilder sb = new StringBuilder();
        sb.append("""
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE html>
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="zh-CN">
                <head>
                  <meta charset="UTF-8"/>
                  <title>""").append(escapeXml(title)).append("""
                </title>
                </head>
                <body>
                  <nav epub:type="toc" id="toc">
                    <h1>目录</h1>
                    <ol>
                """);
        for (int i = 0; i < chapters.size(); i++) {
            sb.append("      <li><a href=\"chapters/")
                    .append(chapterFileName(i))
                    .append("\">")
                    .append(escapeXml(chapters.get(i).getTitle()))
                    .append("</a></li>\n");
        }
        sb.append("""
                    </ol>
                  </nav>
                </body>
                </html>
                """);
        return sb.toString();
    }

    private static String buildTocNcx(String bookUuid, String title, List<Chapter> chapters) {
        StringBuilder sb = new StringBuilder();
        sb.append("""
                <?xml version="1.0" encoding="UTF-8"?>
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                  <head>
                    <meta name="dtb:uid" content=\"""").append(escapeXml(bookUuid)).append("""
                "/>
                    <meta name="dtb:depth" content="1"/>
                  </head>
                  <docTitle><text>""").append(escapeXml(title)).append("""
                </text></docTitle>
                  <navMap>
                """);
        for (int i = 0; i < chapters.size(); i++) {
            sb.append("    <navPoint id=\"navPoint-").append(i + 1)
                    .append("\" playOrder=\"").append(i + 1).append("\">\n")
                    .append("      <navLabel><text>").append(escapeXml(chapters.get(i).getTitle())).append("</text></navLabel>\n")
                    .append("      <content src=\"chapters/").append(chapterFileName(i)).append("\"/>\n")
                    .append("    </navPoint>\n");
        }
        sb.append("  </navMap>\n</ncx>\n");
        return sb.toString();
    }

    private static String buildContentOpf(
            String bookUuid,
            String title,
            String author,
            String language,
            boolean hasCover,
            List<Chapter> chapters) {
        String modified = DateTimeFormatter.ISO_INSTANT.format(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        StringBuilder manifest = new StringBuilder();
        StringBuilder spine = new StringBuilder();

        manifest.append("    <item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>\n");
        manifest.append("    <item id=\"ncx\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/>\n");
        manifest.append("    <item id=\"css\" href=\"styles/main.css\" media-type=\"text/css\"/>\n");
        if (hasCover) {
            manifest.append("    <item id=\"cover-image\" href=\"images/cover.jpg\" media-type=\"image/jpeg\" properties=\"cover-image\"/>\n");
        }

        for (int i = 0; i < chapters.size(); i++) {
            String id = "ch" + (i + 1);
            manifest.append("    <item id=\"").append(id)
                    .append("\" href=\"chapters/").append(chapterFileName(i))
                    .append("\" media-type=\"application/xhtml+xml\"/>\n");
            spine.append("    <itemref idref=\"").append(id).append("\"/>\n");
        }

        String coverMeta = hasCover ? "    <meta name=\"cover\" content=\"cover-image\"/>\n" : "";

        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="BookId">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="BookId">%s</dc:identifier>
                    <dc:title>%s</dc:title>
                    <dc:creator>%s</dc:creator>
                    <dc:language>%s</dc:language>
                    <meta property="dcterms:modified">%s</meta>
                %s  </metadata>
                  <manifest>
                %s  </manifest>
                  <spine toc="ncx">
                %s  </spine>
                </package>
                """.formatted(
                escapeXml(bookUuid),
                escapeXml(title),
                escapeXml(author),
                escapeXml(language),
                modified,
                coverMeta,
                manifest,
                spine
        );
    }

    public static void writeStoredEntry(ZipOutputStream zos, String name, byte[] data) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setMethod(ZipEntry.STORED);
        entry.setSize(data.length);
        entry.setCompressedSize(data.length);
        CRC32 crc = new CRC32();
        crc.update(data);
        entry.setCrc(crc.getValue());
        zos.putNextEntry(entry);
        zos.write(data);
        zos.closeEntry();
    }

    private static void writeUtf8Entry(ZipOutputStream zos, String name, String content) throws IOException {
        writeBytesEntry(zos, name, content.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeBytesEntry(ZipOutputStream zos, String name, byte[] data) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        zos.putNextEntry(entry);
        zos.write(data);
        zos.closeEntry();
    }

    private static String escapeXml(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&apos;");
                default -> {
                    // 过滤非法 XML 控制字符，避免破坏 EPUB 解析
                    if (c == 0x9 || c == 0xA || c == 0xD || (c >= 0x20 && c <= 0xD7FF) || (c >= 0xE000 && c <= 0xFFFD)) {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }
}
