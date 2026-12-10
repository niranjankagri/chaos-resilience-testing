-- The catalog and the orders of the checkout service.

CREATE TABLE products (
    sku         VARCHAR(20)  PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    price_cents BIGINT       NOT NULL CHECK (price_cents > 0)
);

INSERT INTO products (sku, name, price_cents) VALUES
    ('KB-01', 'Mechanical keyboard', 4999),
    ('MS-01', 'Wireless mouse', 1999),
    ('MN-27', '27-inch monitor', 24999);

-- One row per order. The id is also the idempotency key the service sends to the inventory service and
-- the payment provider, so a retried call can never reserve or charge twice.
-- request_key is the client's Idempotency-Key header: the same request sent twice returns the same order.
CREATE TABLE orders (
    id              UUID         PRIMARY KEY,
    request_key     VARCHAR(100) NOT NULL UNIQUE,
    customer_id     VARCHAR(50)  NOT NULL,
    sku             VARCHAR(20)  NOT NULL REFERENCES products (sku),
    quantity        INT          NOT NULL CHECK (quantity > 0),
    amount_cents    BIGINT       NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    payment_id      VARCHAR(50),
    reason          VARCHAR(200),
    -- true while a reservation may still be held for an order that will not be completed
    release_pending BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL
);

-- The reconciler looks for unfinished orders that have not changed for a while.
CREATE INDEX orders_open ON orders (status, updated_at) WHERE status IN ('PENDING', 'PAYMENT_PENDING');
CREATE INDEX orders_release ON orders (updated_at) WHERE release_pending;
