-- Database Setup for Machine Event Processor
-- Run this script to set up the PostgreSQL database

-- Create database (run this as postgres superuser)
-- CREATE DATABASE machine_events_db;

-- Connect to the database
-- \c machine_events_db;

-- The table will be auto-created by Hibernate on first run
-- This is just for reference

/*
CREATE TABLE machine_events (
    id BIGSERIAL PRIMARY KEY,
    event_id VARCHAR(255) NOT NULL,
    event_time TIMESTAMP NOT NULL,
    received_time TIMESTAMP NOT NULL,
    machine_id VARCHAR(255) NOT NULL,
    duration_ms BIGINT NOT NULL,
    defect_count INTEGER NOT NULL,
    factory_id VARCHAR(255),
    line_id VARCHAR(255),
    version BIGINT,
    
    CONSTRAINT uk_event_id UNIQUE (event_id)
);

-- Indexes for performance
CREATE INDEX idx_event_id ON machine_events(event_id);
CREATE INDEX idx_machine_id_event_time ON machine_events(machine_id, event_time);
CREATE INDEX idx_line_id_event_time ON machine_events(line_id, event_time);
*/
