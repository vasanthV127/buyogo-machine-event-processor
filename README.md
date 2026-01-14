# Machine Event Processor - Backend Intern Assignment

A high-performance backend system for processing factory machine events using Java Spring Boot and PostgreSQL.

## Table of Contents
- [Architecture](#architecture)
- [Deduplication & Update Logic](#deduplication--update-logic)
- [Thread Safety](#thread-safety)
- [Data Model](#data-model)
- [Performance Strategy](#performance-strategy)
- [Edge Cases & Assumptions](#edge-cases--assumptions)
- [Setup & Run Instructions](#setup--run-instructions)
- [API Documentation](#api-documentation)
- [Testing](#testing)
- [Future Improvements](#future-improvements)

---

## Architecture

### System Overview
The system follows a **layered architecture** with clear separation of concerns:

```
┌─────────────────────────────────────────┐
│         REST Controllers                │
│    (EventController)                    │
├─────────────────────────────────────────┤
│         Service Layer                   │
│    (EventService - Business Logic)      │
├─────────────────────────────────────────┤
│         Repository Layer                │
│    (Spring Data JPA)                    │
├─────────────────────────────────────────┤
│         Database Layer                  │
│    (PostgreSQL)                         │
└─────────────────────────────────────────┘
```

### Tech Stack
- **Language**: Java 17
- **Framework**: Spring Boot 3.2.1
- **Database**: PostgreSQL
- **ORM**: Spring Data JPA (Hibernate)
- **Build Tool**: Maven
- **Testing**: JUnit 5, Mockito, Spring Boot Test

### Key Components

1. **Controller Layer** (`EventController`)
   - Handles HTTP requests and responses
   - Performs basic request validation
   - Delegates business logic to service layer

2. **Service Layer** (`EventService`)
   - Implements core business logic
   - Handles deduplication, validation, and updates
   - Manages thread-safety using locks
   - Performs statistical calculations

3. **Repository Layer** (`MachineEventRepository`)
   - Provides data access abstraction
   - Implements custom queries for statistics
   - Uses JPA for database operations

4. **Entity Layer** (`MachineEvent`)
   - Represents database schema
   - Includes indexed fields for performance
   - Implements versioning for optimistic locking

---

## Deduplication & Update Logic

### How It Works

The system handles duplicate `eventId` values with the following logic:

```
┌──────────────────────────────────────────────┐
│  Incoming Event with eventId = "E-123"       │
└────────────────┬─────────────────────────────┘
                 │
                 ▼
    ┌────────────────────────┐
    │ Does eventId exist?    │
    └────┬───────────────┬───┘
         │ NO            │ YES
         ▼               ▼
    ┌─────────┐    ┌──────────────────────┐
    │ INSERT  │    │ Compare Payloads     │
    │ (Accept)│    └──────┬───────────┬───┘
    └─────────┘           │ Same      │ Different
                          ▼           ▼
                    ┌──────────┐  ┌──────────────────┐
                    │ DEDUPE   │  │ Compare Received │
                    │ (Ignore) │  │ Times            │
                    └──────────┘  └──┬────────────┬──┘
                                     │ Newer      │ Older
                                     ▼            ▼
                                ┌─────────┐  ┌────────┐
                                │ UPDATE  │  │ IGNORE │
                                │         │  │(Dedupe)│
                                └─────────┘  └────────┘
```

### Payload Comparison

**Payload Hash** is calculated from:
- `machineId`
- `eventTime`
- `durationMs`
- `defectCount`
- `factoryId`
- `lineId`

**Note**: `receivedTime` is NOT part of the payload hash because it's set by the service.

### Update Decision Logic

```java
if (eventId exists) {
    if (payloadHash equals existingHash) {
        → DEDUPE (ignore)
    } else {
        if (newReceivedTime > existingReceivedTime) {
            → UPDATE (overwrite with new data)
        } else {
            → IGNORE (keep existing data)
        }
    }
} else {
    → INSERT (new event)
}
```

---

## Thread Safety

### Multi-Level Thread Safety Approach

The system implements **multiple layers of thread safety** to handle concurrent requests:

#### 1. **Database-Level Constraints**
```sql
CREATE UNIQUE INDEX idx_event_id ON machine_events(eventId);
```
- Ensures no duplicate `eventId` at database level
- PostgreSQL handles concurrent inserts safely

#### 2. **Pessimistic Locking**
```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("SELECT e FROM MachineEvent e WHERE e.eventId = :eventId")
Optional<MachineEvent> findByEventIdForUpdate(@Param("eventId") String eventId);
```
- Prevents concurrent updates to the same event
- Database-level row locking

#### 3. **Application-Level Locks** (ConcurrentHashMap + ReentrantLock)
```java
private final ConcurrentHashMap<String, ReentrantLock> eventLocks = new ConcurrentHashMap<>();

ReentrantLock lock = eventLocks.computeIfAbsent(eventId, k -> new ReentrantLock());
lock.lock();
try {
    // Process event
} finally {
    lock.unlock();
    eventLocks.remove(eventId, lock); // Cleanup
}
```

**Why This Approach?**
- **Fine-grained locking**: Only locks per `eventId`, not entire batch
- **Prevents race conditions**: Multiple threads can't modify same event simultaneously
- **Memory efficient**: Locks are created on-demand and cleaned up after use
- **Deadlock-free**: Locks are always acquired in a consistent order

#### 4. **Transactional Semantics**
```java
@Transactional
public BatchIngestResponse ingestBatch(List<EventRequest> events) {
    // All operations are atomic
}
```
- Ensures ACID properties
- Rollback on failures

### Thread Safety Testing
The test suite includes concurrent ingestion tests simulating **10 threads** processing **1000 events** simultaneously.

---

## Data Model

### Database Schema

```sql
CREATE TABLE machine_events (
    id BIGSERIAL PRIMARY KEY,
    event_id VARCHAR(255) NOT NULL UNIQUE,
    event_time TIMESTAMP NOT NULL,
    received_time TIMESTAMP NOT NULL,
    machine_id VARCHAR(255) NOT NULL,
    duration_ms BIGINT NOT NULL,
    defect_count INTEGER NOT NULL,
    factory_id VARCHAR(255),
    line_id VARCHAR(255),
    version BIGINT,  -- Optimistic locking
    
    CONSTRAINT idx_event_id UNIQUE (event_id)
);

-- Performance Indexes
CREATE INDEX idx_machine_id_event_time ON machine_events(machine_id, event_time);
CREATE INDEX idx_line_id_event_time ON machine_events(line_id, event_time);
```

### Entity Structure

```java
@Entity
@Table(name = "machine_events")
public class MachineEvent {
    @Id @GeneratedValue private Long id;
    @Column(unique = true) private String eventId;
    private Instant eventTime;
    private Instant receivedTime;
    private String machineId;
    private Long durationMs;
    private Integer defectCount;
    private String factoryId;
    private String lineId;
    @Version private Long version;  // For optimistic locking
}
```

### Why These Indexes?

1. **`idx_event_id`** (UNIQUE): Fast deduplication lookups
2. **`idx_machine_id_event_time`**: Optimizes stats queries by machine
3. **`idx_line_id_event_time`**: Optimizes top-defect-lines queries

---

## Performance Strategy

### Goal: Process 1000 events in < 1 second

#### Optimization Techniques

1. **Batch Processing**
   ```java
   spring.jpa.properties.hibernate.jdbc.batch_size=50
   spring.jpa.properties.hibernate.order_inserts=true
   spring.jpa.properties.hibernate.order_updates=true
   ```
   - Hibernate batches multiple inserts into single SQL statements
   - Reduces database round trips

2. **Database Indexing**
   - Strategic indexes on frequently queried columns
   - Unique index on `eventId` for fast lookups
   - Composite indexes for range queries

3. **Connection Pooling** (HikariCP)
   ```properties
   spring.datasource.hikari.maximum-pool-size=20
   spring.datasource.hikari.minimum-idle=5
   ```
   - Reuses database connections
   - Reduces connection overhead

4. **Fine-Grained Locking**
   - Lock only specific `eventId`, not entire table
   - Allows parallel processing of different events

5. **Optimized Queries**
   - Custom JPA queries using aggregations
   - Avoids loading unnecessary data (projections)

6. **In-Memory Validation**
   - Validates events before database operations
   - Rejects invalid events early

### Measured Performance
See [BENCHMARK.md](BENCHMARK.md) for detailed performance measurements.

---

## Edge Cases & Assumptions

### Handled Edge Cases

1. **Duplicate Events**
   - ✅ Identical payload → Deduped
   - ✅ Different payload + newer receivedTime → Updated
   - ✅ Different payload + older receivedTime → Ignored

2. **Invalid Events**
   - ✅ `durationMs < 0` → Rejected
   - ✅ `durationMs > 6 hours` → Rejected
   - ✅ `eventTime > 15 minutes in future` → Rejected
   - ✅ Missing required fields → Rejected

3. **Special Values**
   - ✅ `defectCount = -1` → Stored but ignored in defect calculations

4. **Time Boundaries**
   - ✅ `start` is inclusive
   - ✅ `end` is exclusive

5. **Concurrent Access**
   - ✅ Multiple threads can safely ingest events
   - ✅ No race conditions or data corruption

### Assumptions

1. **`receivedTime` Handling**
   - Assumption: Service sets `receivedTime` on receipt
   - Client-provided `receivedTime` in payload is **ignored** for new events
   - For updates, we compare `receivedTime` from the payload to determine "winning" record

2. **Time Zone**
   - All timestamps are in **UTC** (ISO 8601 format)

3. **Database Availability**
   - PostgreSQL must be running and accessible
   - Connection details configured in `application.properties`

4. **Event ID Uniqueness**
   - `eventId` is globally unique across all machines
   - Format: Any string (e.g., "E-123")

5. **Factory & Line IDs**
   - Optional fields for organizational hierarchy
   - Can be `null` or empty

### Tradeoffs

| Decision | Benefit | Tradeoff |
|----------|---------|----------|
| Pessimistic locking | Prevents race conditions | Slight performance overhead for concurrent same-eventId updates |
| In-memory lock map | Fine-grained concurrency control | Small memory overhead for active events |
| Hibernate batching | Faster bulk inserts | Slightly delayed constraint violation detection |
| Index on all query fields | Fast reads | Slower writes (index maintenance) |

---

## Setup & Run Instructions

### Prerequisites

1. **Java 17** or higher
2. **PostgreSQL 13+** installed and running
3. **Maven 3.8+**

### Step 1: Database Setup

```bash
# Login to PostgreSQL
psql -U postgres

# Create database
CREATE DATABASE machine_events_db;

# Exit
\q
```

### Step 2: Configure Database

Edit `src/main/resources/application.properties`:

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/machine_events_db
spring.datasource.username=postgres
spring.datasource.password=your_password  # Change this
```

### Step 3: Build Project

```bash
cd /path/to/Buyogo
mvn clean install
```

### Step 4: Run Application

```bash
mvn spring-boot:run
```

Application starts on **http://localhost:8080**

### Step 5: Verify Running

```bash
curl http://localhost:8080/api/events/batch -H "Content-Type: application/json" -d '[]'
```

Expected response:
```json
{"accepted":0,"deduped":0,"updated":0,"rejected":0,"rejections":[]}
```

---

## API Documentation

### 1. Batch Ingest Events

**Endpoint**: `POST /api/events/batch`

**Request Body**:
```json
[
  {
    "eventId": "E-1",
    "eventTime": "2026-01-15T10:12:03.123Z",
    "receivedTime": "2026-01-15T10:12:04.500Z",
    "machineId": "M-001",
    "durationMs": 4312,
    "defectCount": 0,
    "factoryId": "F01",
    "lineId": "L-001"
  }
]
```

**Response**:
```json
{
  "accepted": 950,
  "deduped": 30,
  "updated": 10,
  "rejected": 10,
  "rejections": [
    {"eventId": "E-99", "reason": "INVALID_DURATION"}
  ]
}
```

### 2. Get Machine Statistics

**Endpoint**: `GET /api/stats`

**Query Parameters**:
- `machineId` (required): Machine identifier
- `start` (required): Start time (ISO 8601, inclusive)
- `end` (required): End time (ISO 8601, exclusive)

**Example**:
```
GET /api/stats?machineId=M-001&start=2026-01-15T00:00:00Z&end=2026-01-15T06:00:00Z
```

**Response**:
```json
{
  "machineId": "M-001",
  "start": "2026-01-15T00:00:00Z",
  "end": "2026-01-15T06:00:00Z",
  "eventsCount": 1200,
  "defectsCount": 6,
  "avgDefectRate": 1.0,
  "status": "Healthy"
}
```

### 3. Get Top Defect Lines

**Endpoint**: `GET /api/stats/top-defect-lines`

**Query Parameters**:
- `factoryId` (required): Factory identifier
- `from` (required): Start time (ISO 8601, inclusive)
- `to` (required): End time (ISO 8601, exclusive)
- `limit` (optional): Max results (default: 10)

**Example**:
```
GET /api/stats/top-defect-lines?factoryId=F01&from=2026-01-15T00:00:00Z&to=2026-01-16T00:00:00Z&limit=5
```

**Response**:
```json
[
  {
    "lineId": "L-001",
    "totalDefects": 150,
    "eventCount": 500,
    "defectsPercent": 30.0
  }
]
```

---

## Testing

### Run All Tests

```bash
mvn test
```

### Test Coverage

The test suite includes **11+ comprehensive tests**:

1. ✅ Identical duplicate eventId → deduped
2. ✅ Different payload + newer receivedTime → update happens
3. ✅ Different payload + older receivedTime → ignored
4. ✅ Invalid duration rejected
5. ✅ Future eventTime rejected
6. ✅ DefectCount = -1 ignored in defect totals
7. ✅ start/end boundary correctness (inclusive/exclusive)
8. ✅ Thread-safety test: concurrent ingestion
9. ✅ Healthy status when defect rate < 2.0
10. ✅ Warning status when defect rate ≥ 2.0
11. ✅ Top defect lines correct ordering

### Test Execution

Tests use **H2 in-memory database** for speed and isolation.

---

## Future Improvements

### If I Had More Time

1. **Caching Layer**
   - Add Redis for caching frequently queried stats
   - Reduce database load for read-heavy workloads

2. **Async Processing**
   - Use message queue (RabbitMQ/Kafka) for event ingestion
   - Decouple ingestion from processing

3. **Advanced Monitoring**
   - Add Prometheus metrics
   - Grafana dashboards for real-time monitoring
   - Alert system for high defect rates

4. **API Rate Limiting**
   - Prevent abuse with rate limiting
   - Use Spring's rate limiter or Redis-based solution

5. **Event Sourcing**
   - Store complete event history
   - Allow time-travel queries and auditing

6. **Partitioning**
   - Partition database by time ranges
   - Improve query performance for large datasets

7. **GraphQL API**
   - Add GraphQL for flexible querying
   - Reduce over-fetching

8. **Docker Containerization**
   - Create Docker Compose setup
   - Easier deployment and scaling

9. **CI/CD Pipeline**
   - Automated testing on push
   - Automated deployment to staging/production

10. **Better Error Handling**
    - Custom exception classes
    - Detailed error responses with trace IDs

---

## Author

**Vasanth**  
Backend Intern Assignment for Buyogo

## License

This project is created for educational and assessment purposes.
