package dev.oj.platform.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class SchedulingConfigTest {

    private static final Duration MOT_LAN = Duration.ofHours(1);

    @EnableScheduling
    static class BatLichNen {
    }

    @Test
    @DisplayName("★ bật luồng ảo rồi, mọi tác vụ fixedDelay khác đều kẹt thì reaper vẫn chạy đúng nhịp")
    void tac_vu_ket_khong_giu_reaper() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class))
                .withUserConfiguration(BatLichNen.class, SchedulingConfig.class)
                .run(ctx -> {
                    var env = ctx.getEnvironment();
                    assertThat(env.getProperty("spring.threads.virtual.enabled", Boolean.class))
                            .as("test này chỉ có nghĩa khi luồng ảo đang bật").isTrue();
                    int soLuong = env.getProperty("spring.task.scheduling.pool.size", Integer.class, 1);
                    TaskScheduler lich = ctx.getBean(TaskScheduler.class);
                    var nha = new CountDownLatch(1);
                    var reaperDaChay = new CountDownLatch(1);
                    try {
                        for (int i = 1; i < soLuong; i++) {
                            lich.scheduleWithFixedDelay(() -> cho(nha), MOT_LAN);
                        }
                        lich.scheduleWithFixedDelay(reaperDaChay::countDown, MOT_LAN);

                        assertThat(reaperDaChay.await(5, TimeUnit.SECONDS))
                                .as("Bật luồng ảo thì Spring Boot thay bộ lập lịch bằng loại chạy "
                                        + "mọi tác vụ fixedDelay trên MỘT luồng, và "
                                        + "spring.task.scheduling.pool.size mất tác dụng. Một job "
                                        + "kẹt là reaper đứng theo, bài quá lease không ai thu hồi (R1)")
                                .isTrue();
                    } finally {
                        nha.countDown();
                    }
                });
    }

    private static void cho(CountDownLatch nha) {
        try {
            nha.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
