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
