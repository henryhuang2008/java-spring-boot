package com.flashdeal.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.flashdeal.entity.Product;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Param;

public interface ProductMapper extends BaseMapper<Product> {
    LocalDateTime currentDatabaseTime();

    int deductStock(@Param("productId") long productId,
                    @Param("eligibilityTime") LocalDateTime eligibilityTime);
}
