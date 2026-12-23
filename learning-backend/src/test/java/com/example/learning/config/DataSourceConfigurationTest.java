package com.example.learning.config;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

class DataSourceConfigurationTest {
    @Test
    void customDataSourceBindsPoolLimitsWithoutOpeningADatabaseConnection() {
        new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class))
            .withUserConfiguration(DataSourceConfig.class)
            .withPropertyValues(
                "spring.datasource.url=jdbc:postgresql://127.0.0.1:55438/learning_core_20261030",
                "spring.datasource.username=postgres",
                "spring.datasource.hikari.connection-timeout=4321",
                "spring.datasource.hikari.validation-timeout=987",
                "spring.datasource.hikari.initialization-fail-timeout=0")
            .run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(DataSource.class);
                assertThat(context.getBean(DataSource.class)).isInstanceOf(HikariDataSource.class);
                HikariDataSource pool = (HikariDataSource) context.getBean(DataSource.class);
                assertThat(pool.getConnectionTimeout()).isEqualTo(4321);
                assertThat(pool.getValidationTimeout()).isEqualTo(987);
                assertThat(pool.getInitializationFailTimeout()).isZero();
                assertThat(pool.getHikariPoolMXBean()).as("binding does not open the pool").isNull();
            });
    }
}
