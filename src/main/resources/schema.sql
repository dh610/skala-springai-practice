CREATE TABLE IF NOT EXISTS orders (
    id VARCHAR(32) PRIMARY KEY,
    owner_id VARCHAR(100) NOT NULL,
    product VARCHAR(200) NOT NULL,
    status VARCHAR(50) NOT NULL,
    eta VARCHAR(50) NOT NULL
);

CREATE TABLE IF NOT EXISTS tickets (
    no VARCHAR(32) PRIMARY KEY,
    order_id VARCHAR(32) NOT NULL REFERENCES orders(id),
    user_id VARCHAR(100) NOT NULL,
    type VARCHAR(20) NOT NULL CHECK (type IN ('EXCHANGE', 'REFUND')),
    reason VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'APPROVED')),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS tickets_status_created_at_idx ON tickets(status, created_at);
CREATE UNIQUE INDEX IF NOT EXISTS tickets_one_pending_idx
    ON tickets(order_id, user_id, type) WHERE status = 'PENDING';

-- Spring AI 1.1.8의 기본 VARCHAR(36)는 tenant:user:session 대화 ID에 부족하다.
CREATE TABLE IF NOT EXISTS spring_ai_chat_memory (
    conversation_id VARCHAR(255) NOT NULL,
    content TEXT NOT NULL,
    type VARCHAR(10) NOT NULL CHECK (type IN ('USER', 'ASSISTANT', 'SYSTEM', 'TOOL')),
    "timestamp" TIMESTAMP NOT NULL
);
ALTER TABLE spring_ai_chat_memory ALTER COLUMN conversation_id TYPE VARCHAR(255);
CREATE INDEX IF NOT EXISTS spring_ai_chat_memory_conversation_id_timestamp_idx
    ON spring_ai_chat_memory(conversation_id, "timestamp");
