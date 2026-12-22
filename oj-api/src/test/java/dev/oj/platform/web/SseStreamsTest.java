package dev.oj.platform.web;

import dev.oj.platform.config.AppProperties;
import dev.oj.platform.config.AppPropertiesGia;
import dev.oj.platform.error.DomainException;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SseStreamsTest {

    private static final int TRAN = 3;

    private final AtomicInteger daDangKy = new AtomicInteger();
    private final AtomicInteger daDong = new AtomicInteger();
    private CurrentUser nguoiGoi = new CurrentUser(1, "dev", Role.USER);

    private final SseStreams streams = new SseStreams(() -> nguoiGoi, AppPropertiesGia.voiSse(
            new AppProperties.Sse(Duration.ofMinutes(5), Duration.ofMillis(50), TRAN)));

    @AfterEach
    void tat() {
        streams.shutdown();
    }

    private SseEmitter mo() {
        return streams.mo(emitter -> {
            daDangKy.incrementAndGet();
            return daDong::incrementAndGet;
        });
    }

    private List<SseEmitter> moHetTran() {
        return IntStream.range(0, TRAN).mapToObj(i -> mo()).toList();
    }

    @Test
    @DisplayName("★ một người mở quá trần → 429 và không đăng ký thêm nguồn nào; người khác vẫn mở được")
    void qua_tran_thi_tu_choi() {
        moHetTran();

        assertThatThrownBy(this::mo)
                .isInstanceOf(TooManyStreamsException.class)
                .hasFieldOrPropertyWithValue("kind", DomainException.Kind.RATE_LIMITED)
                .hasFieldOrPropertyWithValue("code", "sse.qua_nhieu_luong");
        assertThat(daDangKy).hasValue(TRAN);

        nguoiGoi = new CurrentUser(2, "khac", Role.USER);
        assertThatCode(this::mo).as("trần tính theo từng người").doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ mở hỏng (404, Redis chết) hoặc bài đã chấm xong thì trả chỗ ngay — không thì tải lại vài lần là hết chỗ")
    void mo_hong_hoac_da_xong_thi_tra_cho_ngay() {
        for (int i = 0; i < TRAN; i++) {
            assertThatThrownBy(() -> streams.mo(emitter -> {
                throw new IllegalStateException("không tìm thấy");
            })).isInstanceOf(IllegalStateException.class);
            streams.mo(emitter -> null);
        }

        assertThatCode(this::moHetTran).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ luồng đóng TRƯỚC khi Spring gắn callback vẫn được nhịp ping dọn: đóng nguồn và trả chỗ")
    void dong_som_thi_nhip_ping_don() throws InterruptedException {
        moHetTran().forEach(SseEmitter::complete);

        for (int i = 0; i < 200 && daDong.get() < TRAN; i++) {
            Thread.sleep(25);
        }

        assertThat(daDong).as("nguồn không đóng là một listener Redis sống mãi").hasValue(TRAN);
        assertThatCode(this::moHetTran).doesNotThrowAnyException();
    }
}
