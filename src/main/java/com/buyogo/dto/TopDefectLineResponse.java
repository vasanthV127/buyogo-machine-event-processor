package com.buyogo.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TopDefectLineResponse {
    
    private String lineId;
    private long totalDefects;
    private long eventCount;
    private double defectsPercent;
}
