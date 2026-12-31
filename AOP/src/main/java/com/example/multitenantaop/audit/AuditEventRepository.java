package com.example.multitenantaop.audit;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {
    List<AuditEvent> findByOrderIdOrderByOccurredAtAsc(Long orderId);
}
