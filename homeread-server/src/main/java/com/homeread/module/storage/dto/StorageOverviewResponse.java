package com.homeread.module.storage.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class StorageOverviewResponse {
    private long diskTotalBytes;
    private long diskUsableBytes;
    private long diskUsedBytes;
    private double diskUsagePercent;
    private boolean warning;
    private long booksDirBytes;
    private long coversDirBytes;
    private long apksDirBytes;
    private long tmpDirBytes;
}
