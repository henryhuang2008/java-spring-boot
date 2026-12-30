package com.example.orderintake.persistence;

import com.example.orderintake.OrderSubmission;
import com.example.orderintake.OrderSubmissionConflictException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.jdbc.core.JdbcTemplate;

class OrderStoreTest {
    @Mock
    private JdbcTemplate jdbcTemplate;

    private OrderStore store;
    private OrderSubmission submission;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        store = new OrderStore(jdbcTemplate, new ObjectMapper());
        submission = new OrderSubmission(UUID.randomUUID(), "customer", new BigDecimal("12.50"), "USD");
    }

    @Test
    void matchingExistingOrderSucceeds() {
        when(jdbcTemplate.queryForObject(any(String.class), eq(Boolean.class), any(), any()))
                .thenReturn(true);

        assertDoesNotThrow(() -> store.createOrVerify(submission));
    }

    @Test
    void conflictingExistingOrderFails() {
        when(jdbcTemplate.queryForObject(any(String.class), eq(Boolean.class), any(), any()))
                .thenReturn(false);

        assertThrows(OrderSubmissionConflictException.class, () -> store.createOrVerify(submission));
    }
}
