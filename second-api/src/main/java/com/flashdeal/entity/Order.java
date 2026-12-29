package com.flashdeal.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("t_order")
public class Order {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String orderNo;
    private Long userId;
    private Long productId;
    private BigDecimal orderAmount;
    private LocalDateTime createdAt;

    public Order() {
    }

    public Order(String orderNo, Long userId, Long productId, BigDecimal orderAmount) {
        this.orderNo = orderNo;
        this.userId = userId;
        this.productId = productId;
        this.orderAmount = orderAmount;
    }

    public Long getId() { return id; }
    public String getOrderNo() { return orderNo; }
    public Long getUserId() { return userId; }
    public Long getProductId() { return productId; }
    public BigDecimal getOrderAmount() { return orderAmount; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
