package com.buyogo.repository;

import com.buyogo.entity.MachineEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface MachineEventRepository extends JpaRepository<MachineEvent, Long> {
    
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM MachineEvent e WHERE e.eventId = :eventId")
    Optional<MachineEvent> findByEventIdForUpdate(@Param("eventId") String eventId);
    
    Optional<MachineEvent> findByEventId(String eventId);
    
    @Query("SELECT COUNT(e) FROM MachineEvent e WHERE e.machineId = :machineId " +
           "AND e.eventTime >= :start AND e.eventTime < :end")
    long countByMachineIdAndTimeRange(
        @Param("machineId") String machineId,
        @Param("start") Instant start,
        @Param("end") Instant end
    );
    
    @Query("SELECT SUM(e.defectCount) FROM MachineEvent e WHERE e.machineId = :machineId " +
           "AND e.eventTime >= :start AND e.eventTime < :end AND e.defectCount >= 0")
    Long sumDefectsByMachineIdAndTimeRange(
        @Param("machineId") String machineId,
        @Param("start") Instant start,
        @Param("end") Instant end
    );
    
    @Query(value = "SELECT line_id, SUM(defect_count) as total_defects, COUNT(*) as event_count " +
           "FROM machine_events WHERE factory_id = :factoryId " +
           "AND event_time >= :from AND event_time < :to " +
           "AND defect_count >= 0 AND line_id IS NOT NULL " +
           "GROUP BY line_id " +
           "ORDER BY SUM(defect_count) DESC " +
           "LIMIT :limit", 
           nativeQuery = true)
    List<Object[]> findTopDefectLines(
        @Param("factoryId") String factoryId,
        @Param("from") Instant from,
        @Param("to") Instant to,
        @Param("limit") int limit
    );
}
