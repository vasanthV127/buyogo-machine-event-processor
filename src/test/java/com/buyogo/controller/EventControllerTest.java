package com.buyogo.controller;

import com.buyogo.dto.BatchIngestResponse;
import com.buyogo.dto.EventRequest;
import com.buyogo.dto.StatsResponse;
import com.buyogo.dto.TopDefectLineResponse;
import com.buyogo.service.EventService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(EventController.class)
class EventControllerTest {
    
    @Autowired
    private MockMvc mockMvc;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    @MockBean
    private EventService eventService;
    
    @Test
    void testBatchIngestEndpoint() throws Exception {
        // Arrange
        List<EventRequest> events = List.of(
            EventRequest.builder()
                .eventId("E-1")
                .eventTime(Instant.now())
                .receivedTime(Instant.now())
                .machineId("M-001")
                .durationMs(1000L)
                .defectCount(0)
                .build()
        );
        
        BatchIngestResponse response = BatchIngestResponse.builder()
            .accepted(1)
            .deduped(0)
            .updated(0)
            .rejected(0)
            .build();
        
        when(eventService.ingestBatch(any())).thenReturn(response);
        
        // Act & Assert
        mockMvc.perform(post("/api/events/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(events)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(1))
                .andExpect(jsonPath("$.rejected").value(0));
    }
    
    @Test
    void testGetStatsEndpoint() throws Exception {
        // Arrange
        Instant start = Instant.parse("2026-01-15T00:00:00Z");
        Instant end = Instant.parse("2026-01-15T06:00:00Z");
        
        StatsResponse response = StatsResponse.builder()
            .machineId("M-001")
            .start(start)
            .end(end)
            .eventsCount(100)
            .defectsCount(5)
            .avgDefectRate(0.83)
            .status("Healthy")
            .build();
        
        when(eventService.getStats(anyString(), any(Instant.class), any(Instant.class)))
            .thenReturn(response);
        
        // Act & Assert
        mockMvc.perform(get("/api/stats")
                .param("machineId", "M-001")
                .param("start", "2026-01-15T00:00:00Z")
                .param("end", "2026-01-15T06:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.machineId").value("M-001"))
                .andExpect(jsonPath("$.eventsCount").value(100))
                .andExpect(jsonPath("$.status").value("Healthy"));
    }
    
    @Test
    void testTopDefectLinesEndpoint() throws Exception {
        // Arrange
        Instant from = Instant.parse("2026-01-15T00:00:00Z");
        Instant to = Instant.parse("2026-01-15T06:00:00Z");
        
        List<TopDefectLineResponse> response = List.of(
            TopDefectLineResponse.builder()
                .lineId("L-001")
                .totalDefects(50)
                .eventCount(100)
                .defectsPercent(50.0)
                .build()
        );
        
        when(eventService.getTopDefectLines(anyString(), any(Instant.class), any(Instant.class), anyInt()))
            .thenReturn(response);
        
        // Act & Assert
        mockMvc.perform(get("/api/stats/top-defect-lines")
                .param("factoryId", "F01")
                .param("from", "2026-01-15T00:00:00Z")
                .param("to", "2026-01-15T06:00:00Z")
                .param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].lineId").value("L-001"))
                .andExpect(jsonPath("$[0].totalDefects").value(50));
    }
}
