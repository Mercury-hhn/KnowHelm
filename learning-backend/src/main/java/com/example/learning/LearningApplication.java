package com.example.learning;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 启动类：用于启动在线学习平台后端服务。
 */
@EnableCaching
@EnableScheduling
@EnableAsync
@MapperScan({"com.example.learning.**.mapper", "com.example.learning.ai", "com.example.learning.audit"})
@ConfigurationPropertiesScan
@SpringBootApplication
public class LearningApplication {

    /**
     * 应用入口。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(LearningApplication.class, args);
    }
}

