package dev.oj.platform.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.listener.Topic;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class NgheRedisTest {

    private final AtomicBoolean dangChay = new AtomicBoolean(true);
    private final CountDownLatch dangThem = new CountDownLatch(1);
    private final CountDownLatch themXong = new CountDownLatch(1);

    private final NgheRedis ngheRedis = new NgheRedis(new RedisMessageListenerContainer() {
        @Override
        public boolean isRunning() {
            return dangChay.get();
        }

        @Override
        public void addMessageListener(MessageListener nguoiNghe, Topic kenh) {
            dangThem.countDown();
            try {
                themXong.await();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    });

    private CompletableFuture<String> nghe() {
        return CompletableFuture.supplyAsync(() -> ngheRedis.nghe("kenh", (tin, mau) -> { }) == null ? "chưa nghe được" : "đang nghe");
    }

    @Test
    @DisplayName("TT-36 · máy chủ bắt đầu tắt khi còn người chờ tới lượt → người đó được báo chưa nghe được, không ôm một luồng không bao giờ có tin")
    void may_chu_tat_khi_con_nguoi_cho_toi_luot() throws Exception {
        var nguoiDau = nghe();
        dangThem.await();
        var nguoiCho = nghe();
        Thread.sleep(200);
        dangChay.set(false);
        themXong.countDown();

        assertThat(nguoiDau).succeedsWithin(Duration.ofSeconds(5)).isEqualTo("đang nghe");
        assertThat(nguoiCho).succeedsWithin(Duration.ofSeconds(5)).isEqualTo("chưa nghe được");
    }
}
