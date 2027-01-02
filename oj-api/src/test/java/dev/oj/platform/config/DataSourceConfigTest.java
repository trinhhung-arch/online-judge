package dev.oj.platform.config;

import com.zaxxer.hikari.HikariConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class DataSourceConfigTest {

    @ParameterizedTest(name = "pool {0}")
    @ValueSource(strings = {"app", "judge"})
    @DisplayName("★ NT-24 · chờ connection tối đa 5 giây: kho chết mà chờ 30 giây như mặc định thì thí sinh đợi cả phút")
    void cho_connection_toi_da_5_giay(String pool) {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .run(ctx -> assertThat(Binder.get(ctx.getEnvironment())
                        .bind("oj.datasource." + pool, HikariConfig.class).get().getConnectionTimeout())
                        .isEqualTo(5_000));
    }
}
