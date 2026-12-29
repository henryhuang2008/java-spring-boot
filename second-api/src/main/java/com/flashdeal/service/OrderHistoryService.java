package com.flashdeal.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flashdeal.dto.OrderDetailVO;
import com.flashdeal.dto.PageResponse;
import com.flashdeal.mapper.OrderMapper;
import org.springframework.stereotype.Service;

@Service
public class OrderHistoryService {
    private final OrderMapper orders;

    public OrderHistoryService(OrderMapper orders) {
        this.orders = orders;
    }

    public PageResponse<OrderDetailVO> history(long buyerId, long pageNumber, long pageSize) {
        Page<OrderDetailVO> page = new Page<>(pageNumber, pageSize);
        return PageResponse.from(orders.selectHistory(page, buyerId));
    }
}
