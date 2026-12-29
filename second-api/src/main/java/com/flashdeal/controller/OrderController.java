package com.flashdeal.controller;

import com.flashdeal.annotation.RateLimit;
import com.flashdeal.dto.OrderDetailVO;
import com.flashdeal.dto.PageResponse;
import com.flashdeal.dto.SeckillRequest;
import com.flashdeal.dto.SeckillResponse;
import com.flashdeal.service.OrderHistoryService;
import com.flashdeal.service.OrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderHistoryService history;
    private final OrderService orders;

    public OrderController(OrderHistoryService history, OrderService orders) {
        this.history = history;
        this.orders = orders;
    }

    @GetMapping("/me")
    public PageResponse<OrderDetailVO> mine(@AuthenticationPrincipal Jwt jwt,
                                            @RequestParam(defaultValue = "1") @Min(1) long page,
                                            @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size) {
        return history.history(Long.parseLong(jwt.getSubject()), page, size);
    }

    @PostMapping("/seckill")
    @RateLimit
    public ResponseEntity<SeckillResponse> seckill(@AuthenticationPrincipal Jwt jwt,
                                                    @Valid @RequestBody SeckillRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                orders.create(Long.parseLong(jwt.getSubject()), request.productId()));
    }
}
