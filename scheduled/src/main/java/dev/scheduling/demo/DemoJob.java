package dev.scheduling.demo;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
class DemoJob {
    private static final Logger log = LoggerFactory.getLogger(DemoJob.class);
    private final AtomicLong count = new AtomicLong();

    void run(String mode) {
        log.info("Demo job executed mode={} count={} timestamp={}", mode, count.incrementAndGet(), Instant.now());
    }
}
