package com.kaoyan.boya;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.kaoyan.boya.mapper")
public class BoyaOsApplication {
    public static void main(String[] args) {
        SpringApplication.run(BoyaOsApplication.class, args);
    }
}
