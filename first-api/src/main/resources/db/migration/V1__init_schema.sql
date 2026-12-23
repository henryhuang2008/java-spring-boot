CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE categories (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    user_id BIGINT NOT NULL REFERENCES users(id),
    UNIQUE (user_id, name),
    UNIQUE (id, user_id)
);

CREATE TABLE expenses (
    id BIGSERIAL PRIMARY KEY,
    amount NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    description VARCHAR(255) NOT NULL,
    expense_date DATE NOT NULL,
    category_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL REFERENCES users(id),
    FOREIGN KEY (category_id, user_id) REFERENCES categories(id, user_id)
);

CREATE INDEX expenses_user_date_idx ON expenses(user_id, expense_date);

CREATE TABLE budgets (
    id BIGSERIAL PRIMARY KEY,
    month_year VARCHAR(7) NOT NULL CHECK (month_year ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    limit_amount NUMERIC(12,2) NOT NULL CHECK (limit_amount > 0),
    category_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL REFERENCES users(id),
    FOREIGN KEY (category_id, user_id) REFERENCES categories(id, user_id),
    UNIQUE (user_id, category_id, month_year)
);
