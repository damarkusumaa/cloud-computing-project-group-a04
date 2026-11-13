CREATE TABLE event (
    id          BIGSERIAL PRIMARY KEY,
    name        TEXT NOT NULL,
    venue       TEXT NOT NULL,
    starts_at   TIMESTAMPTZ NOT NULL,
    sales_open  BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE ticket_type (
    id          BIGSERIAL PRIMARY KEY,
    event_id    BIGINT NOT NULL REFERENCES event(id),
    name        TEXT NOT NULL,
    price       NUMERIC(12,2) NOT NULL CHECK (price >= 0),
    quota       INT NOT NULL CHECK (quota >= 0),
    available   INT NOT NULL CHECK (available >= 0 AND available <= quota)
);
CREATE TABLE app_user (
    id          BIGSERIAL PRIMARY KEY,
    subject     TEXT UNIQUE NOT NULL,
    username    TEXT NOT NULL,
    role_name   TEXT NOT NULL
);
CREATE TABLE orders (
    id              BIGSERIAL PRIMARY KEY,
    code            TEXT UNIQUE NOT NULL,
    user_id         BIGINT NOT NULL REFERENCES app_user(id),
    ticket_type_id  BIGINT NOT NULL REFERENCES ticket_type(id),
    quantity        INT NOT NULL CHECK (quantity BETWEEN 1 AND 4),
    amount          NUMERIC(12,2) NOT NULL,
    status          TEXT NOT NULL,
    expires_at      TIMESTAMPTZ NOT NULL,
    paid_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE payment (
    id               BIGSERIAL PRIMARY KEY,
    order_id         BIGINT UNIQUE NOT NULL REFERENCES orders(id),
    provider         TEXT NOT NULL,
    provider_txn_id  TEXT NOT NULL,
    amount           NUMERIC(12,2) NOT NULL,
    status           TEXT NOT NULL,
    verified_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (provider, provider_txn_id)
);
CREATE TABLE payment_notification (
    id                BIGSERIAL PRIMARY KEY,
    provider          TEXT NOT NULL,
    notification_key  TEXT NOT NULL,
    order_code        TEXT NOT NULL,
    raw_status        TEXT NOT NULL,
    outcome           TEXT NOT NULL,
    received_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (provider, notification_key)
);
CREATE TABLE ticket (
    id          BIGSERIAL PRIMARY KEY,
    order_id    BIGINT NOT NULL REFERENCES orders(id),
    seq         INT NOT NULL,
    qr_token    TEXT UNIQUE NOT NULL,
    token_hash  TEXT UNIQUE NOT NULL,
    status      TEXT NOT NULL DEFAULT 'VALID',
    used_at     TIMESTAMPTZ,
    used_by     TEXT,
    UNIQUE (order_id, seq)
);
