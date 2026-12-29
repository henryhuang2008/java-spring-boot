package com.flashdeal;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.flashdeal.mapper")
public class FlashDealApplication {
    public static void main(String[] args) {
        SpringApplication.run(FlashDealApplication.class, args);
    }
}
