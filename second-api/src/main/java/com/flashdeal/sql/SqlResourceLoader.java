package com.flashdeal.sql;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class SqlResourceLoader {
    public String load(String path) throws IOException {
        return new ClassPathResource("sql/" + path).getContentAsString(StandardCharsets.UTF_8);
    }
}
