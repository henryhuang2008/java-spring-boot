CREATE TABLE budget_alert_events (
    event_id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    category_id BIGINT NOT NULL,
    category_name VARCHAR(100) NOT NULL,
    month_year VARCHAR(7) NOT NULL,
    spent_amount NUMERIC(12,2) NOT NULL,
    limit_amount NUMERIC(12,2) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, category_id, month_year)
);

CREATE INDEX budget_alert_events_pending_idx
    ON budget_alert_events(next_attempt_at) WHERE published_at IS NULL;

CREATE TABLE notifications (
    id BIGSERIAL PRIMARY KEY,
    event_id UUID NOT NULL UNIQUE REFERENCES budget_alert_events(event_id),
    user_id BIGINT NOT NULL REFERENCES users(id),
    category_id BIGINT NOT NULL,
    category_name VARCHAR(100) NOT NULL,
    month_year VARCHAR(7) NOT NULL,
    spent_amount NUMERIC(12,2) NOT NULL,
    limit_amount NUMERIC(12,2) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    read_at TIMESTAMPTZ,
    UNIQUE (user_id, category_id, month_year)
);

CREATE INDEX notifications_user_id_desc_idx ON notifications(user_id, id DESC);
