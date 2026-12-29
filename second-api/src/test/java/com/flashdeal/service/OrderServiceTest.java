package com.flashdeal.service;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.flashdeal.dto.SeckillResponse;
import com.flashdeal.exception.OrderUnavailableException;
import java.math.BigDecimal;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    @Mock RedissonClient redisson;
    @Mock RLock lock;
    @Mock SeckillOrderTransaction transaction;

    @Test
    void holdsBuyerProductLockUntilTransactionalCallReturns() throws Exception {
        when(redisson.getLock("flashdeal:lock:seckill:7:11")).thenReturn(lock);
        when(lock.tryLock(2, TimeUnit.SECONDS)).thenReturn(true);
        SeckillResponse created = new SeckillResponse(1L, "order", 11L, new BigDecimal("19.99"));
        when(transaction.create(7, 11)).thenReturn(created);

        assertSame(created, new OrderService(redisson, transaction).create(7, 11));

        InOrder order = inOrder(lock, transaction);
        order.verify(lock).tryLock(2, TimeUnit.SECONDS);
        order.verify(transaction).create(7, 11);
        order.verify(lock).unlock();
    }

    @Test
    void lockTimeoutSkipsDatabaseWrite() throws Exception {
        when(redisson.getLock("flashdeal:lock:seckill:7:11")).thenReturn(lock);
        when(lock.tryLock(2, TimeUnit.SECONDS)).thenReturn(false);

        assertThrows(OrderUnavailableException.class, () -> new OrderService(redisson, transaction).create(7, 11));
        verify(transaction, org.mockito.Mockito.never()).create(7, 11);
    }
}
