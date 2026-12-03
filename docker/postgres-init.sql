-- Runs once, when the PostgreSQL data volume is first created.
-- The chat-service uses database "chat" (created by POSTGRES_DB); the assistant-service has its own.
CREATE DATABASE assistant OWNER support;
