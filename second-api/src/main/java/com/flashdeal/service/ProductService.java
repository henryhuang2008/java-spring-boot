package com.flashdeal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flashdeal.dto.PageResponse;
import com.flashdeal.dto.ProductResponse;
import com.flashdeal.entity.Product;
import com.flashdeal.mapper.ProductMapper;
import org.springframework.stereotype.Service;

@Service
public class ProductService {
    private final ProductMapper products;

    public ProductService(ProductMapper products) {
        this.products = products;
    }

    public PageResponse<ProductResponse> list(long pageNumber, long pageSize) {
        Page<Product> page = new Page<>(pageNumber, pageSize);
        products.selectPage(page, Wrappers.<Product>lambdaQuery()
                .orderByDesc(Product::getCreatedAt).orderByDesc(Product::getId));
        Page<ProductResponse> responses = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        responses.setRecords(page.getRecords().stream().map(product -> new ProductResponse(
                product.getId(), product.getName(), product.getDescription(),
                product.getOriginalPrice(), product.getFlashPrice(),
                product.getStartTime(), product.getEndTime())).toList());
        return PageResponse.from(responses);
    }
}
