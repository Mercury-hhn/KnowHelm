package com.example.learning.test;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
@Profile("test")
public class TestEnvironmentGuardConfiguration {

    @Bean
    InitializingBean testEnvironmentGuard(Environment environment) {
        return () -> TestEnvironmentGuard.validate(environment);
    }
}
