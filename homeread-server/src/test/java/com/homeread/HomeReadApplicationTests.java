package com.homeread;

import com.homeread.common.enums.BookFormat;
import com.homeread.config.HomeReadProperties;
import com.homeread.module.convert.engine.ConvertResult;
import com.homeread.module.convert.engine.EpubNormalizeConverter;
import com.homeread.module.convert.engine.TxtToEpubConverter;
import com.homeread.module.storage.service.CoverImageHelper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;

class HomeReadApplicationTests {

    @Test
    void bookFormatExtensionParsingWorks() {
        assertThat(BookFormat.fromExtension(".epub")).contains(BookFormat.EPUB);
        assertThat(BookFormat.fromExtension("mobi")).contains(BookFormat.MOBI);
        assertThat(BookFormat.fromExtension("AZW3")).contains(BookFormat.AZW3);
        assertThat(BookFormat.fromExtension("pdf")).contains(BookFormat.PDF);
        assertThat(BookFormat.fromExtension("txt")).contains(BookFormat.TXT);
        assertThat(BookFormat.fromExtension("exe")).isEmpty();
    }

    @Test
    void txtToEpubGeneratesValidEpub3AndHandlesGbkEncoding(@TempDir Path tempDir) throws Exception {
        HomeReadProperties props = new HomeReadProperties();
        CoverImageHelper coverHelper = new CoverImageHelper(props);
        TxtToEpubConverter txtConverter = new TxtToEpubConverter(coverHelper);
        EpubNormalizeConverter epubNormalizer = new EpubNormalizeConverter(coverHelper);

        Path gbkTxt = tempDir.resolve("测试小说.txt");
        String content = """
                第一章 初遇
                春风拂过江南水乡，灯火渐渐亮起。
                这是第一段正文内容。

                第二章 远行
                清晨薄雾弥漫，小舟缓缓驶离码头。
                """;
        Files.writeString(gbkTxt, content, Charset.forName("GB18030"));

        Path workDir = tempDir.resolve("work");
        Files.createDirectories(workDir);

        ConvertResult result = txtConverter.convert(gbkTxt, workDir, null);
        assertThat(result.getTargetFormat()).isEqualTo(BookFormat.EPUB);
        assertThat(result.getPageCount()).isEqualTo(2);
        assertThat(result.getOutputBookFile()).exists();
        assertThat(result.getOutputCoverFile()).exists();
        assertThat(Files.size(result.getOutputCoverFile())).isLessThanOrEqualTo(35 * 1024);

        // 验证 EPUB 规范：mimetype 必须为首个无压缩 STORED 条目
        try (ZipFile zip = new ZipFile(result.getOutputBookFile().toFile())) {
            ZipEntry first = zip.entries().nextElement();
            assertThat(first.getName()).isEqualTo("mimetype");
            assertThat(first.getMethod()).isEqualTo(ZipEntry.STORED);
            assertThat(zip.getEntry("OEBPS/nav.xhtml")).isNotNull();
            assertThat(zip.getEntry("OEBPS/content.opf")).isNotNull();
        }

        // 验证生成的 EPUB 也能被 EpubNormalizeConverter 顺利二次解析
        Path normDir = tempDir.resolve("norm");
        Files.createDirectories(normDir);
        ConvertResult normalized = epubNormalizer.convert(result.getOutputBookFile(), normDir, null);
        assertThat(normalized.getTitle()).isEqualTo("测试小说");
        assertThat(normalized.getPageCount()).isEqualTo(2);
    }
}
