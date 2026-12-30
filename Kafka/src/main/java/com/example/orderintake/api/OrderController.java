package com.example.orderintake.api;

import com.example.orderintake.admission.OrderAdmission;
import com.example.orderintake.messaging.OrderPublisher;
import com.example.orderintake.OrderSubmission;

import jakarta.validation.Valid;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.KafkaException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orders")
public class OrderController {
    private final OrderPublisher publisher;
    private final OrderAdmission admission;

    public OrderController(OrderPublisher publisher, OrderAdmission admission) {
        this.publisher = publisher;
        this.admission = admission;
    }

    @PostMapping
    public ResponseEntity<?> submit(@Valid @RequestBody OrderSubmission submission)
            throws ExecutionException, TimeoutException {
        if (!admission.isOpen()) {
            return retryableError("Order admission is closed. Retry with the same orderId and payload.");
        }
        try {
            publisher.publish(submission);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return unavailable();
        }
        return ResponseEntity.accepted().body(Map.of("orderId", submission.orderId(), "status", "accepted"));
    }

    @ExceptionHandler({ExecutionException.class, TimeoutException.class, KafkaException.class})
    public ResponseEntity<Map<String, String>> publicationFailed(Exception exception) {
        return unavailable();
    }

    private ResponseEntity<Map<String, String>> unavailable() {
        return retryableError("Kafka publication was not confirmed. Retry with the same orderId and payload.");
    }

    private ResponseEntity<Map<String, String>> retryableError(String message) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header("Retry-After", "1")
                .body(Map.of("error", message));
    }
}
