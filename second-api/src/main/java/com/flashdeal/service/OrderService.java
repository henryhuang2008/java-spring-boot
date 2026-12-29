package com.flashdeal.service;

import com.flashdeal.dto.SeckillResponse;
import com.flashdeal.exception.OrderUnavailableException;
import java.util.concurrent.TimeUnit;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.springframework.stereotype.Service;

@Service
public class OrderService {
    private final RedissonClient redisson;
    private final SeckillOrderTransaction transaction;

    public OrderService(RedissonClient redisson, SeckillOrderTransaction transaction) {
        this.redisson = redisson;
        this.transaction = transaction;
    }

    public SeckillResponse create(long buyerId, long productId) {
        RLock lock;
        try {
            lock = redisson.getLock("flashdeal:lock:seckill:" + buyerId + ":" + productId);
            if (!lock.tryLock(2, TimeUnit.SECONDS)) {
                throw new OrderUnavailableException("The order is busy. Try again shortly.");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new OrderUnavailableException("The order was interrupted.", exception);
        } catch (RedisException exception) {
            throw new OrderUnavailableException("Ordering is temporarily unavailable.", exception);
        }
        try {
            return transaction.create(buyerId, productId);
        } finally {
            try {
                lock.unlock();
            } catch (RedisException exception) {
                throw new OrderUnavailableException("Ordering is temporarily unavailable.", exception);
            }
        }
    }
}
