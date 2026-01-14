package com.buyogo.service;

import com.buyogo.dto.BatchIngestResponse;
import com.buyogo.dto.EventRequest;
import com.buyogo.dto.StatsResponse;
import com.buyogo.dto.TopDefectLineResponse;
import com.buyogo.entity.MachineEvent;
import com.buyogo.repository.MachineEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

@Service
@RequiredArgsConstructor
@Slf4j
public class EventService {
    
    private final MachineEventRepository repository;
    private final ConcurrentHashMap<String, ReentrantLock> eventLocks = new ConcurrentHashMap<>();
    
    private static final long MAX_DURATION_MS = 6 * 60 * 60 * 1000; // 6 hours
    private static final long FUTURE_TIME_THRESHOLD_MS = 15 * 60 * 1000; // 15 minutes
    private static final double HEALTHY_THRESHOLD = 2.0;
    
    @Transactional
    public BatchIngestResponse ingestBatch(List<EventRequest> events) {
        BatchIngestResponse response = BatchIngestResponse.builder()
            .accepted(0)
            .deduped(0)
            .updated(0)
            .rejected(0)
            .rejections(new ArrayList<>())
            .build();
        
        Instant now = Instant.now();
        
        for (EventRequest event : events) {
            processEvent(event, now, response);
        }
        
        return response;
    }
    
    private void processEvent(EventRequest event, Instant now, BatchIngestResponse response) {
        // Validate event
        String validationError = validateEvent(event, now);
        if (validationError != null) {
            response.setRejected(response.getRejected() + 1);
            response.getRejections().add(
                new BatchIngestResponse.RejectionDetail(event.getEventId(), validationError)
            );
            return;
        }
        
        // Thread-safe processing using per-eventId locks
        ReentrantLock lock = eventLocks.computeIfAbsent(event.getEventId(), k -> new ReentrantLock());
        lock.lock();
        try {
            Optional<MachineEvent> existingOpt = repository.findByEventIdForUpdate(event.getEventId());
            
            if (existingOpt.isPresent()) {
                MachineEvent existing = existingOpt.get();
                String existingHash = existing.getPayloadHash();
                String newHash = buildPayloadHash(event);
                
                if (existingHash.equals(newHash)) {
                    // Identical payload - dedupe
                    response.setDeduped(response.getDeduped() + 1);
                } else {
                    // Different payload - check receivedTime
                    if (event.getReceivedTime().isAfter(existing.getReceivedTime())) {
                        // Update
                        updateEvent(existing, event);
                        repository.save(existing);
                        response.setUpdated(response.getUpdated() + 1);
                    } else {
                        // Older receivedTime - ignore
                        response.setDeduped(response.getDeduped() + 1);
                    }
                }
            } else {
                // New event - insert
                MachineEvent newEvent = MachineEvent.builder()
                    .eventId(event.getEventId())
                    .eventTime(event.getEventTime())
                    .receivedTime(now) // Set by service, ignore request payload
                    .machineId(event.getMachineId())
                    .durationMs(event.getDurationMs())
                    .defectCount(event.getDefectCount())
                    .factoryId(event.getFactoryId())
                    .lineId(event.getLineId())
                    .build();
                
                repository.save(newEvent);
                response.setAccepted(response.getAccepted() + 1);
            }
        } finally {
            lock.unlock();
            // Clean up lock if no longer needed
            eventLocks.remove(event.getEventId(), lock);
        }
    }
    
    private String validateEvent(EventRequest event, Instant now) {
        if (event.getEventId() == null || event.getEventId().isBlank()) {
            return "MISSING_EVENT_ID";
        }
        
        if (event.getMachineId() == null || event.getMachineId().isBlank()) {
            return "MISSING_MACHINE_ID";
        }
        
        if (event.getEventTime() == null) {
            return "MISSING_EVENT_TIME";
        }
        
        if (event.getDurationMs() == null) {
            return "MISSING_DURATION";
        }
        
        if (event.getDefectCount() == null) {
            return "MISSING_DEFECT_COUNT";
        }
        
        if (event.getDurationMs() < 0 || event.getDurationMs() > MAX_DURATION_MS) {
            return "INVALID_DURATION";
        }
        
        if (event.getEventTime().isAfter(now.plusMillis(FUTURE_TIME_THRESHOLD_MS))) {
            return "FUTURE_EVENT_TIME";
        }
        
        return null;
    }
    
    private String buildPayloadHash(EventRequest event) {
        return String.format("%s|%s|%d|%d|%s|%s",
            event.getMachineId(),
            event.getEventTime(),
            event.getDurationMs(),
            event.getDefectCount(),
            event.getFactoryId() != null ? event.getFactoryId() : "",
            event.getLineId() != null ? event.getLineId() : "");
    }
    
    private void updateEvent(MachineEvent existing, EventRequest newData) {
        existing.setEventTime(newData.getEventTime());
        existing.setReceivedTime(Instant.now());
        existing.setMachineId(newData.getMachineId());
        existing.setDurationMs(newData.getDurationMs());
        existing.setDefectCount(newData.getDefectCount());
        existing.setFactoryId(newData.getFactoryId());
        existing.setLineId(newData.getLineId());
    }
    
    @Transactional(readOnly = true)
    public StatsResponse getStats(String machineId, Instant start, Instant end) {
        long eventsCount = repository.countByMachineIdAndTimeRange(machineId, start, end);
        
        Long defectsCount = repository.sumDefectsByMachineIdAndTimeRange(machineId, start, end);
        if (defectsCount == null) {
            defectsCount = 0L;
        }
        
        // Calculate window hours
        double windowHours = Duration.between(start, end).getSeconds() / 3600.0;
        double avgDefectRate = windowHours > 0 ? defectsCount / windowHours : 0.0;
        
        String status = avgDefectRate < HEALTHY_THRESHOLD ? "Healthy" : "Warning";
        
        return StatsResponse.builder()
            .machineId(machineId)
            .start(start)
            .end(end)
            .eventsCount(eventsCount)
            .defectsCount(defectsCount)
            .avgDefectRate(Math.round(avgDefectRate * 100.0) / 100.0)
            .status(status)
            .build();
    }
    
    @Transactional(readOnly = true)
    public List<TopDefectLineResponse> getTopDefectLines(String factoryId, Instant from, Instant to, int limit) {
        List<Object[]> results = repository.findTopDefectLines(factoryId, from, to, limit);
        List<TopDefectLineResponse> responses = new ArrayList<>();
        
        for (Object[] row : results) {
            String lineId = (String) row[0];
            Long totalDefects = ((Number) row[1]).longValue();
            Long eventCount = ((Number) row[2]).longValue();
            
            double defectsPercent = eventCount > 0 
                ? Math.round((totalDefects * 100.0 / eventCount) * 100.0) / 100.0
                : 0.0;
            
            responses.add(TopDefectLineResponse.builder()
                .lineId(lineId)
                .totalDefects(totalDefects)
                .eventCount(eventCount)
                .defectsPercent(defectsPercent)
                .build());
            
            if (responses.size() >= limit) {
                break;
            }
        }
        
        return responses;
    }
}
