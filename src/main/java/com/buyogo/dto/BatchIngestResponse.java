package com.buyogo.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BatchIngestResponse {
    
    private int accepted;
    private int deduped;
    private int updated;
    private int rejected;
    
    @Builder.Default
    private List<RejectionDetail> rejections = new ArrayList<>();
    
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RejectionDetail {
        private String eventId;
        private String reason;
    }
}
