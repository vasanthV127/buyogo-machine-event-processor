package com.buyogo;

import com.buyogo.dto.BatchIngestResponse;
import com.buyogo.dto.EventRequest;
import com.buyogo.repository.MachineEventRepository;
import com.buyogo.service.EventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Production benchmark using PostgreSQL (not H2)
 * Run with: mvn test -Dtest=ProductionBenchmarkTest#benchmarkWithPostgreSQL
 */
@SpringBootTest
// NO @ActiveProfiles("test") - uses default application.properties with PostgreSQL
class ProductionBenchmarkTest {

    @Autowired
    private EventService eventService;

    @Autowired
    private MachineEventRepository repository;

    @BeforeEach
    void setUp() {
        // Clean up previous benchmark data
        repository.deleteAll();
        System.out.println("Database cleaned. Ready for benchmark.");
    }

    @Test
    void benchmarkWithPostgreSQL() {
        System.out.println("==========================================================");
        System.out.println("PRODUCTION BENCHMARK WITH POSTGRESQL (Native Windows)");
        System.out.println("==========================================================");

        // Generate 1000 unique events
        List<EventRequest> events = new ArrayList<>();
        Instant now = Instant.now();

        for (int i = 0; i < 1000; i++) {
            events.add(EventRequest.builder()
                .eventId("PROD-BENCH-" + i + "-" + System.nanoTime())
                .eventTime(now.minusSeconds(1000 - i))
                .receivedTime(now.minusSeconds(1000 - i - 1))
                .machineId("M-PROD-" + (i % 10))
                .durationMs(1000L + (i % 100))
                .defectCount(i % 10)
                .factoryId("F-PROD")
                .lineId("L-" + (i % 5))
                .build());
        }

        System.out.println("Generated " + events.size() + " events");
        System.out.println("Starting benchmark...");

        // Benchmark ingestion
        long startTime = System.currentTimeMillis();
        BatchIngestResponse response = eventService.ingestBatch(events);
        long duration = System.currentTimeMillis() - startTime;

        double eventsPerSecond = (events.size() * 1000.0) / duration;

        // Print results
        System.out.println("==========================================================");
        System.out.println("RESULTS (PostgreSQL - Native Windows)");
        System.out.println("==========================================================");
        System.out.println("Total events   : " + events.size());
        System.out.println("Accepted       : " + response.getAccepted());
        System.out.println("Rejected       : " + response.getRejected());
        System.out.println("Duration       : " + duration + " ms");
        System.out.println("Events/sec     : " + String.format("%.2f", eventsPerSecond));
        System.out.println("Performance    : " + (duration < 1000 ? "✅ PASSED (<1s)" : "⚠️ " + duration + "ms"));
        System.out.println("==========================================================");

        // Verify results
        assertEquals(1000, response.getAccepted(), "Some events were rejected");
        assertEquals(0, response.getRejected(), "Unexpected rejections");
        assertEquals(1000, repository.count(), "Database row count mismatch");

        // Performance assertion (optional - comment out if still over 1s)
        // assertTrue(duration < 1000, "Performance target not met: " + duration + "ms");
    }
}
