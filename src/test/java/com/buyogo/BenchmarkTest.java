package com.buyogo;

import com.buyogo.dto.BatchIngestResponse;
import com.buyogo.dto.EventRequest;
import com.buyogo.repository.MachineEventRepository;
import com.buyogo.service.EventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class BenchmarkTest {

    @Autowired
    private EventService eventService;

    @Autowired
    private MachineEventRepository repository;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
    }

    @Test
    void benchmarkBatchIngestion_1000Events() {

        // -----------------------------
        // Generate 1000 valid events
        // -----------------------------
        List<EventRequest> events = new ArrayList<>();
        Instant now = Instant.now();

        for (int i = 0; i < 1000; i++) {
            events.add(EventRequest.builder()
                .eventId("BENCH-" + i + "-" + System.nanoTime()) // ✅ unique
                .eventTime(now.minusSeconds(1000 - i))           // ✅ Past events (1000 sec ago to 1 sec ago)
                .receivedTime(now.minusSeconds(1000 - i - 1))    // ✅ receivedTime slightly after eventTime
                .machineId("M-BENCH-" + (i % 10))
                .durationMs(1000L + (i % 100))
                .defectCount(i % 10)
                .factoryId("F-BENCH")
                .lineId("L-" + (i % 5))
                .build());
        }

        // -----------------------------
        // Benchmark ingestion
        // -----------------------------
        long startTime = System.currentTimeMillis();
        BatchIngestResponse response = eventService.ingestBatch(events);
        long duration = System.currentTimeMillis() - startTime;

        double eventsPerSecond = (events.size() * 1000.0) / duration;

        // -----------------------------
        // Print benchmark results
        // -----------------------------
        System.out.println("============================================================");
        System.out.println("BENCHMARK RESULTS");
        System.out.println("============================================================");
        System.out.println("Total events   : " + events.size());
        System.out.println("Accepted       : " + response.getAccepted());
        System.out.println("Duration       : " + duration + " ms");
        System.out.println("Events/sec     : " + eventsPerSecond);
        System.out.println("Performance    : " + (duration < 1000 ? "✅ PASSED" : "❌ FAILED"));
        System.out.println("============================================================");

        // -----------------------------
        // Assertions (JUnit style)
        // -----------------------------
        assertEquals(1000, response.getAccepted(), "Some events were rejected");
        assertEquals(1000, repository.count(), "Database row count mismatch");
    }
}
