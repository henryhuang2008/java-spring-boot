CREATE TABLE order_capacity (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    desired_tps INTEGER NOT NULL CHECK (desired_tps >= 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO order_capacity (id, desired_tps) VALUES (1, 50);

CREATE TABLE order_capacity_applied (
    instance_id TEXT PRIMARY KEY,
    desired_tps INTEGER NOT NULL,
    local_tps INTEGER NOT NULL,
    refreshed_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE order_replay_audit (
    replay_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    operator_name TEXT NOT NULL,
    dlt_topic TEXT NOT NULL,
    dlt_partition INTEGER NOT NULL,
    dlt_offset BIGINT NOT NULL,
    order_id UUID NOT NULL,
    requested_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at TIMESTAMPTZ
);
