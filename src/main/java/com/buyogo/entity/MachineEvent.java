package com.buyogo.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "machine_events", indexes = {
    @Index(name = "idx_event_id", columnList = "eventId", unique = true),
    @Index(name = "idx_machine_id_event_time", columnList = "machineId, eventTime"),
    @Index(name = "idx_line_id_event_time", columnList = "lineId, eventTime")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MachineEvent {
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(nullable = false, unique = true)
    private String eventId;
    
    @Column(nullable = false)
    private Instant eventTime;
    
    @Column(nullable = false)
    private Instant receivedTime;
    
    @Column(nullable = false)
    private String machineId;
    
    @Column(nullable = false)
    private Long durationMs;
    
    @Column(nullable = false)
    private Integer defectCount;
    
    @Column
    private String factoryId;
    
    @Column
    private String lineId;
    
    @Version
    private Long version;
    
    /**
     * Returns a hash code based on event data (excluding eventId, receivedTime, id, version)
     * Used for detecting payload changes
     */
    public String getPayloadHash() {
        return String.format("%s|%s|%d|%d|%s|%s", 
            machineId, 
            eventTime, 
            durationMs, 
            defectCount,
            factoryId != null ? factoryId : "",
            lineId != null ? lineId : "");
    }
}
