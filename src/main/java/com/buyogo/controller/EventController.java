package com.buyogo.controller;

import com.buyogo.dto.BatchIngestResponse;
import com.buyogo.dto.EventRequest;
import com.buyogo.dto.StatsResponse;
import com.buyogo.dto.TopDefectLineResponse;
import com.buyogo.service.EventService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Slf4j
public class EventController {
    
    private final EventService eventService;
    
    @PostMapping("/events/batch")
    public ResponseEntity<BatchIngestResponse> ingestBatch(@RequestBody List<EventRequest> events) {
        log.info("Received batch of {} events", events.size());
        long startTime = System.currentTimeMillis();
        
        BatchIngestResponse response = eventService.ingestBatch(events);
        
        long duration = System.currentTimeMillis() - startTime;
        log.info("Processed {} events in {} ms", events.size(), duration);
        
        return ResponseEntity.ok(response);
    }
    
    @GetMapping("/stats")
    public ResponseEntity<StatsResponse> getStats(
            @RequestParam String machineId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant end) {
        
        log.info("Getting stats for machine {} from {} to {}", machineId, start, end);
        StatsResponse response = eventService.getStats(machineId, start, end);
        
        return ResponseEntity.ok(response);
    }
    
    @GetMapping("/stats/top-defect-lines")
    public ResponseEntity<List<TopDefectLineResponse>> getTopDefectLines(
            @RequestParam String factoryId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "10") int limit) {
        
        log.info("Getting top {} defect lines for factory {} from {} to {}", limit, factoryId, from, to);
        List<TopDefectLineResponse> response = eventService.getTopDefectLines(factoryId, from, to, limit);
        
        return ResponseEntity.ok(response);
    }
}
