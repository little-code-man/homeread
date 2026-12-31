package com.homeread.module.book.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class BookDeleteCheckResponse {

    private Long bookId;
    private String title;
    private long fileSize;
    private List<ActiveReaderInfo> activeReaders;

    @Data
    @Builder
    public static class ActiveReaderInfo {
        private Long userId;
        private String nickname;
        private BigDecimal progressPercent;
        private LocalDateTime lastReadAt;
    }
}
