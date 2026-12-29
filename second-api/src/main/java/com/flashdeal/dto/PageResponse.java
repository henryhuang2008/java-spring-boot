package com.flashdeal.dto;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.util.List;

public record PageResponse<T>(List<T> records, long total, long page, long size) {
    public static <T> PageResponse<T> from(Page<T> source) {
        return new PageResponse<>(source.getRecords(), source.getTotal(), source.getCurrent(), source.getSize());
    }
}
