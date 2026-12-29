package com.flashdeal.controller;

import com.flashdeal.dto.OrderDetailVO;
import com.flashdeal.dto.PageResponse;
import com.flashdeal.service.OrderHistoryService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderHistoryService history;

    public OrderController(OrderHistoryService history) {
        this.history = history;
    }

    @GetMapping("/me")
    public PageResponse<OrderDetailVO> mine(@AuthenticationPrincipal Jwt jwt,
                                            @RequestParam(defaultValue = "1") @Min(1) long page,
                                            @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size) {
        return history.history(Long.parseLong(jwt.getSubject()), page, size);
    }
}
