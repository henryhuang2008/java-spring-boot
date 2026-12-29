package com.flashdeal.dto;

import java.math.BigDecimal;

public record SeckillResponse(Long orderId, String orderNo, Long productId, BigDecimal orderAmount) {
}
