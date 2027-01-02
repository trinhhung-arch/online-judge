package dev.oj.platform.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Cửa duy nhất để nghe một kênh Redis. Đăng ký và bỏ nghe đi từng người một: hai người đầu tiên cùng vào thì thư viện
 * mở hai đường nghe, mỗi tin tới hai lần; người cuối rời đi đúng lúc người mới vào thì người mới không nhận được gì.
 */
@Component
public class NgheRedis {

    private static final Logger log = LoggerFactory.getLogger(NgheRedis.class);

    private static final String KHONG_NGHE_DUOC =
            "Không nghe được Redis: {}. Người mở luồng trực tiếp lùi về hỏi định kỳ.";

    private final RedisMessageListenerContainer container;
    private final Lock luot = new ReentrantLock();

    public NgheRedis(RedisMessageListenerContainer container) {
        this.container = container;
    }

    /** Trả null khi Redis không trả lời, hoặc máy chủ đang khởi động hay đang tắt. */
    public AutoCloseable nghe(String kenh, MessageListener nguoiNghe) {
        if (!toiLuot()) {
            return null;
        }
        ChannelTopic topic = ChannelTopic.of(kenh);
        try {
            if (!container.isRunning()) {
                return null;
            }
            container.addMessageListener(nguoiNghe, topic);
            return () -> thoiNghe(nguoiNghe, topic);
        } catch (RuntimeException e) {
            log.warn(KHONG_NGHE_DUOC, e.toString());
            SseStreams.dongIm(() -> container.removeMessageListener(nguoiNghe, topic));
            return null;
        } finally {
            luot.unlock();
        }
    }

    // Redis treo thì mỗi lần thử mất vài trăm mili giây: xếp hàng không có hạn thì người thứ 300 chờ cả phút.
    private boolean toiLuot() {
        try {
            return luot.tryLock(container.getMaxSubscriptionRegistrationWaitingTime(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void thoiNghe(MessageListener nguoiNghe, ChannelTopic topic) {
        luot.lock();
        try {
            container.removeMessageListener(nguoiNghe, topic);
        } finally {
            luot.unlock();
        }
    }
}
