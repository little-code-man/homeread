package com.homeread.module.storage.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class StorageCleanupResponse {
    private int deletedTmpDirs;
    private int deletedOrphanFiles;
    private long reclaimedBytes;
}
