package com.yviang.gobeyond;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.yviang.gobeyond.mapper")
public class GoBeyondApplication {

    public static void main(String[] args) {
        SpringApplication.run(GoBeyondApplication.class, args);
    }

}
