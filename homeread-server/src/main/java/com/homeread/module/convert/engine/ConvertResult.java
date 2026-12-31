package com.homeread.module.convert.engine;

import com.homeread.common.enums.BookFormat;
import lombok.Builder;
import lombok.Data;

import java.nio.file.Path;

@Data
@Builder
public class ConvertResult {
    private BookFormat targetFormat;
    private Path outputBookFile;
    private Path outputCoverFile;
    private String title;
    private String author;
    private String description;
    private String language;
    private int pageCount;
    private int wordCount;
}
