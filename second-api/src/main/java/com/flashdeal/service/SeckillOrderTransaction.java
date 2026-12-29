package com.flashdeal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.flashdeal.dto.SeckillResponse;
import com.flashdeal.entity.Order;
import com.flashdeal.entity.Product;
import com.flashdeal.exception.OrderConflictException;
import com.flashdeal.exception.ResourceNotFoundException;
import com.flashdeal.mapper.OrderMapper;
import com.flashdeal.mapper.ProductMapper;
import java.time.LocalDateTime;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SeckillOrderTransaction {
    private final OrderMapper orders;
    private final ProductMapper products;

    public SeckillOrderTransaction(OrderMapper orders, ProductMapper products) {
        this.orders = orders;
        this.products = products;
    }

    @Transactional(rollbackFor = Exception.class)
    public SeckillResponse create(long buyerId, long productId) {
        Long existing = orders.selectCount(Wrappers.<Order>lambdaQuery()
                .eq(Order::getUserId, buyerId).eq(Order::getProductId, productId));
        if (existing > 0) {
            throw new OrderConflictException("duplicate-order", "You already ordered this product.");
        }
        Product product = products.selectById(productId);
        if (product == null) {
            throw new ResourceNotFoundException("Product not found.");
        }
        LocalDateTime eligibilityTime = products.currentDatabaseTime();
        if (products.deductStock(productId, eligibilityTime) == 0) {
            throw rejection(product, eligibilityTime);
        }
        Order order = new Order(UUID.randomUUID().toString(), buyerId,
                productId, product.getFlashPrice());
        try {
            orders.insert(order);
        } catch (DuplicateKeyException exception) {
            if (exception.getMostSpecificCause().getMessage().contains("uk_user_product")) {
                throw new OrderConflictException("duplicate-order", "You already ordered this product.");
            }
            throw exception;
        }
        return new SeckillResponse(order.getId(), order.getOrderNo(), productId, order.getOrderAmount());
    }

    private OrderConflictException rejection(Product product, LocalDateTime eligibilityTime) {
        if (eligibilityTime.isBefore(product.getStartTime())) {
            return new OrderConflictException("sale-not-started", "The sale has not started.");
        }
        if (!eligibilityTime.isBefore(product.getEndTime())) {
            return new OrderConflictException("sale-ended", "The sale has ended.");
        }
        return new OrderConflictException("sold-out", "The product is sold out.");
    }
}
