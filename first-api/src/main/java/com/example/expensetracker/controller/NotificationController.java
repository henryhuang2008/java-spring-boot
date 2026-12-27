package com.example.expensetracker.controller;

import com.example.expensetracker.dto.NotificationResponse;
import com.example.expensetracker.dto.PageResponse;
import com.example.expensetracker.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notifications")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized")
public class NotificationController {
    private final NotificationService service;

    public NotificationController(NotificationService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "List owned budget alerts")
    public PageResponse<NotificationResponse> list(@RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return service.list(page, size);
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Mark an owned budget alert as read")
    @ApiResponse(responseCode = "204", description = "Notification marked read")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    public ResponseEntity<Void> markRead(@PathVariable long id) {
        service.markRead(id);
        return ResponseEntity.noContent().build();
    }
}
