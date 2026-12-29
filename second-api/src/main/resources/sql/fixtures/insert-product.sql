INSERT INTO t_product
    (name, description, original_price, flash_price, stock, start_time, end_time)
VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP(6) - INTERVAL 1 HOUR,
        CURRENT_TIMESTAMP(6) + INTERVAL 1 DAY);
