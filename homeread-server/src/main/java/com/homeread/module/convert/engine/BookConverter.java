package com.homeread.module.convert.engine;

import com.homeread.common.enums.BookFormat;

import java.nio.file.Path;

/**
 * 电子书格式解析与转换策略接口。
 * 阶段四按源格式分别实现：TXT/EPUB/PDF（纯 Java）与 MOBI/AZW3（轻量 Python KindleUnpack）。
 */
public interface BookConverter {

    boolean supports(BookFormat sourceFormat, BookFormat targetFormat);

    ConvertResult convert(Path sourceFile, Path workDir, String chapterRegex) throws Exception;
}
