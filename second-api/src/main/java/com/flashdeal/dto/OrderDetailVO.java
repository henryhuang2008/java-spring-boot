package com.flashdeal.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderDetailVO(Long orderId, String orderNo, String buyerUsername, Long productId,
                            String productName, BigDecimal orderAmount, LocalDateTime createdAt) {
}
