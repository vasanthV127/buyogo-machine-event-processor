# Machine Event Processor

Backend system for processing factory machine events built with Spring Boot and PostgreSQL.

## Quick Start

```bash
# 1. Create PostgreSQL database
createdb machine_events_db

# 2. Update database credentials in src/main/resources/application.properties

# 3. Build and run
mvn clean install
mvn spring-boot:run
```

## API Endpoints

- `POST /api/events/batch` - Ingest events
- `GET /api/stats?machineId=M-001&start=...&end=...` - Get machine statistics
- `GET /api/stats/top-defect-lines?factoryId=F01&from=...&to=...` - Get top defect lines

## Documentation

- [README.md](README.md) - Complete architecture and setup guide
- [BENCHMARK.md](BENCHMARK.md) - Performance benchmarks

## Testing

```bash
mvn test
```

**Author**: Vasanth  
**Assignment**: Buyogo Backend Intern
