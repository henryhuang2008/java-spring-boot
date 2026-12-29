package com.flashdeal.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flashdeal.dto.OrderDetailVO;
import com.flashdeal.entity.Order;
import org.apache.ibatis.annotations.Param;

public interface OrderMapper extends BaseMapper<Order> {
    Page<OrderDetailVO> selectHistory(Page<OrderDetailVO> page, @Param("buyerId") long buyerId);
}
