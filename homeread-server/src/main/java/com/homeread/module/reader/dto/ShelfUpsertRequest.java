package com.homeread.module.reader.dto;

import com.homeread.common.enums.ShelfStatus;
import lombok.Data;

@Data
public class ShelfUpsertRequest {
    private ShelfStatus shelfStatus;
    private Boolean pinned;
}
