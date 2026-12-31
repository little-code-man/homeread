package com.homeread.module.reader.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class SyncProgressRequest {

    @NotBlank(message = "locatorJson 不能为空")
    private String locatorJson;

    private String chapterTitle;

    @DecimalMin(value = "0.00")
    @DecimalMax(value = "100.00")
    private BigDecimal progressPercent;

    private Integer pageNumber;
    private String deviceName;
}
