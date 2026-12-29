package com.flashdeal.controller;

import com.flashdeal.dto.PageResponse;
import com.flashdeal.dto.ProductResponse;
import com.flashdeal.service.ProductService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/products")
public class ProductController {
    private final ProductService products;

    public ProductController(ProductService products) {
        this.products = products;
    }

    @GetMapping
    public PageResponse<ProductResponse> list(@RequestParam(defaultValue = "1") @Min(1) long page,
                                              @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size) {
        return products.list(page, size);
    }

    @GetMapping("/{id}")
    public ProductResponse detail(@PathVariable @Min(1) long id) {
        return products.detail(id);
    }
}
