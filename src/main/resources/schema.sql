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

-- ── 기능 확장: 회원 등급 · 상품 속성 · 배송 추적 ────────────────────────────
-- 규정 문서(회원등급혜택.md)는 이미 인제스트돼 있지만 적용할 회원 데이터가 없었다.
-- 아래 세 테이블이 "규정을 읽는" 에이전트를 "규정을 나에게 적용하는" 에이전트로 만든다.

CREATE TABLE IF NOT EXISTS members (
    user_id VARCHAR(100) PRIMARY KEY,
    tier VARCHAR(20) NOT NULL CHECK (tier IN ('BASIC', 'SILVER', 'GOLD', 'VIP')),
    exemption_used INT NOT NULL DEFAULT 0,
    exemption_year INT NOT NULL
);

CREATE TABLE IF NOT EXISTS products (
    code VARCHAR(32) PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    category VARCHAR(50) NOT NULL,
    returnable BOOLEAN NOT NULL,
    return_fee INT NOT NULL DEFAULT 0,
    block_reason VARCHAR(300)
);

CREATE TABLE IF NOT EXISTS shipment_events (
    id BIGSERIAL PRIMARY KEY,
    order_id VARCHAR(32) NOT NULL REFERENCES orders(id),
    occurred_at TIMESTAMPTZ NOT NULL,
    location VARCHAR(100) NOT NULL,
    status VARCHAR(50) NOT NULL
);
CREATE INDEX IF NOT EXISTS shipment_events_order_idx
    ON shipment_events(order_id, occurred_at);

-- 반품 판정에 필요한 기산점·금액·상품 연결을 기존 orders에 덧붙인다.
ALTER TABLE orders ADD COLUMN IF NOT EXISTS product_code VARCHAR(32);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS delivered_at DATE;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS amount INT NOT NULL DEFAULT 0;

-- 티켓 취소(되돌리기)를 위해 상태 하나를 더 허용한다.
ALTER TABLE tickets DROP CONSTRAINT IF EXISTS tickets_status_check;
ALTER TABLE tickets ADD CONSTRAINT tickets_status_check
    CHECK (status IN ('PENDING', 'APPROVED', 'CANCELLED'));
