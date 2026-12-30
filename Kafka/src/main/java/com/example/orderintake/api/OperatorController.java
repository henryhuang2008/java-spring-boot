package com.example.orderintake.api;

import com.example.orderintake.capacity.CapacityManager;
import com.example.orderintake.replay.OrderReplayService;
import com.example.orderintake.replay.ReplayAdmissionClosedException;
import com.example.orderintake.replay.ReplayIneligibleException;
import com.example.orderintake.replay.ReplayNotFoundException;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal")
public class OperatorController {
    private final CapacityManager capacityManager;
    private final OrderReplayService replayService;

    public OperatorController(CapacityManager capacityManager, OrderReplayService replayService) {
        this.capacityManager = capacityManager;
        this.replayService = replayService;
    }

    @GetMapping("/budget")
    public BudgetView budget() {
        return new BudgetView(capacityManager.status(), capacityManager.reportedReplicas());
    }

    @PutMapping("/budget")
    public BudgetView updateBudget(@RequestBody BudgetRequest request) {
        if (request.desiredTps() == null) {
            throw new IllegalArgumentException("desiredTps is required");
        }
        capacityManager.update(request.desiredTps());
        return budget();
    }

    @PostMapping("/dlt/{partition}/{offset}/replay")
    public OrderReplayService.ReplayResult replay(@PathVariable int partition, @PathVariable long offset,
            HttpServletRequest request) throws InterruptedException, ExecutionException, TimeoutException {
        String operator = (String) request.getAttribute("operatorName");
        return replayService.replay(partition, offset, operator);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalid(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(ReplayNotFoundException.class)
    public ResponseEntity<Map<String, String>> missing(ReplayNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(ReplayIneligibleException.class)
    public ResponseEntity<Map<String, String>> ineligible(ReplayIneligibleException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(ReplayAdmissionClosedException.class)
    public ResponseEntity<Map<String, String>> paused(ReplayAdmissionClosedException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler({DataAccessException.class, ExecutionException.class, TimeoutException.class})
    public ResponseEntity<Map<String, String>> unavailable(Exception exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "The operator action was not confirmed"));
    }

    public record BudgetRequest(Integer desiredTps) {
    }

    public record BudgetView(CapacityManager.BudgetStatus local,
            List<CapacityManager.ReportedReplica> reportedReplicas) {
    }
}
