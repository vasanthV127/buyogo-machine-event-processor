package com.buyogo.service;

import com.buyogo.dto.BatchIngestResponse;
import com.buyogo.dto.EventRequest;
import com.buyogo.dto.StatsResponse;
import com.buyogo.dto.TopDefectLineResponse;
import com.buyogo.entity.MachineEvent;
import com.buyogo.repository.MachineEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class EventServiceTest {
    
    @Autowired
    private EventService eventService;
    
    @Autowired
    private MachineEventRepository repository;
    
    @BeforeEach
    void setUp() {
        repository.deleteAll();
    }
    
    @Test
    void test1_identicalDuplicateEventId_shouldBeDeduplicated() {
        // Arrange
        List<EventRequest> events = new ArrayList<>();
        Instant now = Instant.now();
        
        EventRequest event1 = EventRequest.builder()
            .eventId("E-1")
            .eventTime(now)
            .receivedTime(now)
            .machineId("M-001")
            .durationMs(1000L)
            .defectCount(0)
            .build();
        
        EventRequest event2 = EventRequest.builder()
            .eventId("E-1")
            .eventTime(now)
            .receivedTime(now)
            .machineId("M-001")
            .durationMs(1000L)
            .defectCount(0)
            .build();
        
        events.add(event1);
        events.add(event2);
        
        // Act
        BatchIngestResponse response = eventService.ingestBatch(events);
        
        // Assert
        assertEquals(1, response.getAccepted());
        assertEquals(1, response.getDeduped());
        assertEquals(0, response.getUpdated());
        assertEquals(0, response.getRejected());
        assertEquals(1, repository.count());
    }
    
    @Test
    void test2_differentPayloadNewerReceivedTime_shouldUpdate() {
        // Arrange
        Instant now = Instant.now();
        
        // First insert
        EventRequest event1 = EventRequest.builder()
            .eventId("E-2")
            .eventTime(now)
            .receivedTime(now)
            .machineId("M-001")
            .durationMs(1000L)
            .defectCount(0)
            .build();
        
        eventService.ingestBatch(List.of(event1));
        
        // Second insert with different payload and newer receivedTime
        EventRequest event2 = EventRequest.builder()
            .eventId("E-2")
            .eventTime(now)
            .receivedTime(now.plusSeconds(10))
            .machineId("M-001")
            .durationMs(2000L) // Changed
            .defectCount(1) // Changed
            .build();
        
        // Act
        BatchIngestResponse response = eventService.ingestBatch(List.of(event2));
        
        // Assert
        assertEquals(0, response.getAccepted());
        assertEquals(0, response.getDeduped());
        assertEquals(1, response.getUpdated());
        assertEquals(0, response.getRejected());
        
        MachineEvent updated = repository.findByEventId("E-2").orElseThrow();
        assertEquals(2000L, updated.getDurationMs());
        assertEquals(1, updated.getDefectCount());
    }
    
    @Test
    void test3_differentPayloadSecondRequest_shouldUpdate() {
        // Arrange - receivedTime is set by service, not from request
        Instant now = Instant.now();
        
        // First insert
        EventRequest event1 = EventRequest.builder()
            .eventId("E-3")
            .eventTime(now)
            .receivedTime(now) // Will be ignored by service
            .machineId("M-001")
            .durationMs(2000L)
            .defectCount(1)
            .build();
        
        eventService.ingestBatch(List.of(event1));
        
        // Second request with different payload
        EventRequest event2 = EventRequest.builder()
            .eventId("E-3")
            .eventTime(now)
            .receivedTime(now.minusSeconds(100)) // Will be ignored - service sets Instant.now()
            .machineId("M-001")
            .durationMs(3000L) // Changed
            .defectCount(2) // Changed
            .build();
        
        // Act
        BatchIngestResponse response = eventService.ingestBatch(List.of(event2));
        
        // Assert
        assertEquals(0, response.getAccepted());
        assertEquals(0, response.getDeduped());
        assertEquals(1, response.getUpdated()); // Should update since payload is different
        
        MachineEvent existing = repository.findByEventId("E-3").orElseThrow();
        assertEquals(3000L, existing.getDurationMs()); // Updated value
        assertEquals(2, existing.getDefectCount()); // Updated value
    }
    
    @Test
    void test4_invalidDuration_shouldBeRejected() {
        // Arrange
        List<EventRequest> events = new ArrayList<>();
        Instant now = Instant.now();
        
        // Negative duration
        EventRequest event1 = EventRequest.builder()
            .eventId("E-4")
            .eventTime(now)
            .receivedTime(now)
            .machineId("M-001")
            .durationMs(-100L)
            .defectCount(0)
            .build();
        
        // Duration > 6 hours
        EventRequest event2 = EventRequest.builder()
            .eventId("E-5")
            .eventTime(now)
            .receivedTime(now)
            .machineId("M-001")
            .durationMs(7 * 60 * 60 * 1000L)
            .defectCount(0)
            .build();
        
        events.add(event1);
        events.add(event2);
        
        // Act
        BatchIngestResponse response = eventService.ingestBatch(events);
        
        // Assert
        assertEquals(0, response.getAccepted());
        assertEquals(2, response.getRejected());
        assertEquals(2, response.getRejections().size());
        assertEquals("INVALID_DURATION", response.getRejections().get(0).getReason());
        assertEquals("INVALID_DURATION", response.getRejections().get(1).getReason());
    }
    
    @Test
    void test5_futureEventTime_shouldBeRejected() {
        // Arrange
        Instant futureTime = Instant.now().plus(20, ChronoUnit.MINUTES);
        
        EventRequest event = EventRequest.builder()
            .eventId("E-6")
            .eventTime(futureTime)
            .receivedTime(Instant.now())
            .machineId("M-001")
            .durationMs(1000L)
            .defectCount(0)
            .build();
        
        // Act
        BatchIngestResponse response = eventService.ingestBatch(List.of(event));
        
        // Assert
        assertEquals(0, response.getAccepted());
        assertEquals(1, response.getRejected());
        assertEquals("FUTURE_EVENT_TIME", response.getRejections().get(0).getReason());
    }
    
    @Test
    void test6_defectCountMinusOne_shouldBeIgnoredInDefectCalculations() {
        // Arrange
        Instant now = Instant.now();
        
        EventRequest event1 = EventRequest.builder()
            .eventId("E-7")
            .eventTime(now)
            .receivedTime(now)
            .machineId("M-001")
            .durationMs(1000L)
            .defectCount(-1) // Unknown
            .build();
        
        EventRequest event2 = EventRequest.builder()
            .eventId("E-8")
            .eventTime(now.plusSeconds(10))
            .receivedTime(now.plusSeconds(10))
            .machineId("M-001")
            .durationMs(1000L)
            .defectCount(5)
            .build();
        
        eventService.ingestBatch(List.of(event1, event2));
        
        // Act
        StatsResponse stats = eventService.getStats("M-001", now.minusSeconds(10), now.plusSeconds(20));
        
        // Assert
        assertEquals(2, stats.getEventsCount()); // Both events counted
        assertEquals(5, stats.getDefectsCount()); // Only second event's defects counted
    }
    
    @Test
    void test7_startEndBoundaryCorrectness_inclusiveExclusive() {
        // Arrange
        Instant now = Instant.now();
        Instant start = now.minus(1, ChronoUnit.HOURS);
        Instant end = now.plus(5, ChronoUnit.HOURS);
        
        // Event at start (inclusive - should be included)
        EventRequest event1 = EventRequest.builder()
            .eventId("E-9")
            .eventTime(start)
            .receivedTime(Instant.now())
            .machineId("M-001")
            .durationMs(1000L)
            .defectCount(1)
            .build();
        
        // Event at end (exclusive - should NOT be included)
        EventRequest event2 = EventRequest.builder()
            .eventId("E-10")
            .eventTime(end)
            .receivedTime(Instant.now())
            .machineId("M-001")
            .durationMs(1000L)
            .defectCount(2)
            .build();
        
        // Event before start (should NOT be included)
        EventRequest event3 = EventRequest.builder()
            .eventId("E-11")
            .eventTime(start.minusSeconds(1))
            .receivedTime(Instant.now())
            .machineId("M-001")
            .durationMs(1000L)
            .defectCount(3)
            .build();
        
        eventService.ingestBatch(List.of(event1, event2, event3));
        
        // Act
        StatsResponse stats = eventService.getStats("M-001", start, end);
        
        // Assert
        assertEquals(1, stats.getEventsCount()); // Only event1
        assertEquals(1, stats.getDefectsCount()); // Only event1's defect
    }
    
    @Test
    void test8_threadSafety_concurrentIngestion() throws InterruptedException {
        // Arrange
        int threadCount = 10;
        int eventsPerThread = 100;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicInteger totalAccepted = new AtomicInteger(0);
        
        Instant now = Instant.now();
        
        // Act - Simulate concurrent ingestion
        for (int t = 0; t < threadCount; t++) {
            final int threadId = t;
            executor.submit(() -> {
                try {
                    List<EventRequest> events = new ArrayList<>();
                    for (int i = 0; i < eventsPerThread; i++) {
                        events.add(EventRequest.builder()
                            .eventId("E-" + threadId + "-" + i)
                            .eventTime(now.plusSeconds(i))
                            .receivedTime(now.plusSeconds(i))
                            .machineId("M-001")
                            .durationMs(1000L)
                            .defectCount(i % 3)
                            .build());
                    }
                    BatchIngestResponse response = eventService.ingestBatch(events);
                    totalAccepted.addAndGet(response.getAccepted());
                } finally {
                    latch.countDown();
                }
            });
        }
        
        latch.await();
        executor.shutdown();
        
        // Assert
        assertEquals(threadCount * eventsPerThread, totalAccepted.get());
        assertEquals(threadCount * eventsPerThread, repository.count());
    }
    
    @Test
    void test9_statsHealthyStatus_whenDefectRateLessThanTwo() {
        // Arrange
        Instant start = Instant.parse("2026-01-15T00:00:00Z");
        Instant end = Instant.parse("2026-01-15T06:00:00Z");
        
        EventRequest event = EventRequest.builder()
            .eventId("E-12")
            .eventTime(start.plusSeconds(100))
            .receivedTime(Instant.now())
            .machineId("M-001")
            .durationMs(1000L)
            .defectCount(5) // 5 defects in 6 hours = 0.83 defects/hour
            .build();
        
        eventService.ingestBatch(List.of(event));
        
        // Act
        StatsResponse stats = eventService.getStats("M-001", start, end);
        
        // Assert
        assertEquals("Healthy", stats.getStatus());
        assertTrue(stats.getAvgDefectRate() < 2.0);
    }
    
    @Test
    void test10_statsWarningStatus_whenDefectRateGreaterOrEqualTwo() {
        // Arrange
        Instant now = Instant.now();
        Instant start = now.minus(1, ChronoUnit.HOURS);
        Instant end = now.plus(5, ChronoUnit.HOURS);
        
        EventRequest event = EventRequest.builder()
            .eventId("E-13")
            .eventTime(start.plusSeconds(100))
            .receivedTime(Instant.now())
            .machineId("M-001")
            .durationMs(1000L)
            .defectCount(15) // 15 defects in 6 hours = 2.5 defects/hour
            .build();
        
        eventService.ingestBatch(List.of(event));
        
        // Act
        StatsResponse stats = eventService.getStats("M-001", start, end);
        
        // Assert
        assertEquals("Warning", stats.getStatus());
        assertTrue(stats.getAvgDefectRate() >= 2.0);
    }
    
    @Test
    void test11_topDefectLines_shouldReturnCorrectOrder() {
        // Arrange
        Instant now = Instant.now();
        
        List<EventRequest> events = List.of(
            EventRequest.builder()
                .eventId("E-14")
                .eventTime(now)
                .receivedTime(now)
                .machineId("M-001")
                .factoryId("F01")
                .lineId("L-001")
                .durationMs(1000L)
                .defectCount(10)
                .build(),
            EventRequest.builder()
                .eventId("E-15")
                .eventTime(now.plusSeconds(10))
                .receivedTime(now.plusSeconds(10))
                .machineId("M-002")
                .factoryId("F01")
                .lineId("L-002")
                .durationMs(1000L)
                .defectCount(5)
                .build(),
            EventRequest.builder()
                .eventId("E-16")
                .eventTime(now.plusSeconds(20))
                .receivedTime(now.plusSeconds(20))
                .machineId("M-003")
                .factoryId("F01")
                .lineId("L-001")
                .durationMs(1000L)
                .defectCount(8)
                .build()
        );
        
        eventService.ingestBatch(events);
        
        // Act
        List<TopDefectLineResponse> topLines = eventService.getTopDefectLines(
            "F01", 
            now.minusSeconds(10), 
            now.plusSeconds(30), 
            10
        );
        
        // Assert
        assertEquals(2, topLines.size());
        assertEquals("L-001", topLines.get(0).getLineId()); // 18 total defects
        assertEquals(18, topLines.get(0).getTotalDefects());
        assertEquals(2, topLines.get(0).getEventCount());
        
        assertEquals("L-002", topLines.get(1).getLineId()); // 5 total defects
        assertEquals(5, topLines.get(1).getTotalDefects());
        assertEquals(1, topLines.get(1).getEventCount());
    }
}
