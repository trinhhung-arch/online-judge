package dev.oj.worker.client;

import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.worker.config.WorkerProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class ResultBufferTest {

    @Test
    @DisplayName("★ API lỗi tạm thời (5xx) → giữ lại và thử lại tới khi được, KHÔNG mất")
    void loi_tam_thoi_thi_giu_lai_va_thu_lai() throws Exception {
        var api = new FakeApi();
        api.transientFailures.set(3);

        try (var buffer = new ResultBuffer(api, properties())) {
            buffer.submit(result(1L, Verdict.AC));

            waitUntil(() -> buffer.pendingCount() == 0);
            assertThat(api.sent).extracting(JudgeResultDto::submissionId).containsExactly(1L);
            assertThat(api.attempts).hasValue(4);
        }
    }

    @Test
    @DisplayName("★ API từ chối vĩnh viễn (4xx) → bỏ bản ghi đó, KHÔNG lặp vô hạn")
    void loi_vinh_vien_thi_khong_ket_hang_doi() throws Exception {
        var api = new FakeApi();
        api.permanentFailure = true;

        try (var buffer = new ResultBuffer(api, properties())) {
            buffer.submit(result(1L, Verdict.WA));
            buffer.submit(result(2L, Verdict.AC));

            waitUntil(() -> buffer.pendingCount() == 0 && api.attempts.get() >= 2);
            assertThat(api.sent).isEmpty();
        }
    }

    @Test
    @DisplayName("bị ngắt lúc xếp hàng (slot bị cắt khi tắt) → không tính là chưa gửi, để tắt máy không chờ oan")
    void bi_ngat_luc_xep_hang_thi_khong_tinh_la_chua_gui() {
        try (var buffer = new ResultBuffer(new FakeApi(), properties())) {
            Thread.currentThread().interrupt();
            buffer.submit(result(1L, Verdict.AC));

            assertThat(Thread.interrupted()).as("giữ cờ ngắt cho slot").isTrue();
            assertThat(buffer.pendingCount()).isZero();
        }
    }

    @Test
    void nhieu_ket_qua_deu_toi_dich_theo_thu_tu_bat_ky() throws Exception {
        var api = new FakeApi();

        try (var buffer = new ResultBuffer(api, properties())) {
            for (long id = 1; id <= 5; id++) {
                buffer.submit(result(id, Verdict.AC));
            }

            waitUntil(() -> api.sent.size() == 5);
            assertThat(api.sent).extracting(JudgeResultDto::submissionId)
                    .containsExactlyInAnyOrder(1L, 2L, 3L, 4L, 5L);
        }
    }

    @Test
    @DisplayName("★ BK-05 · API chết lâu: 200 kết quả dồn lại, API sống lại thì gửi đủ, mỗi bài đúng một lần")
    void api_chet_lau_thi_van_gui_du() throws Exception {
        var api = new FakeApi();
        api.transientFailures.set(Integer.MAX_VALUE);

        try (var buffer = new ResultBuffer(api, properties())) {
            for (long id = 1; id <= 200; id++) {
                buffer.submit(result(id, Verdict.AC));
            }
            assertThat(buffer.pendingCount()).isEqualTo(200);

            api.transientFailures.set(0);
            waitUntil(() -> buffer.pendingCount() == 0);
            assertThat(api.sent).extracting(JudgeResultDto::submissionId).hasSize(200).doesNotHaveDuplicates();
        }
    }

    private static class FakeApi extends JudgeApiClient {

        final List<JudgeResultDto> sent = new CopyOnWriteArrayList<>();
        final AtomicInteger attempts = new AtomicInteger();
        final AtomicInteger transientFailures = new AtomicInteger();
        volatile boolean permanentFailure;

        FakeApi() {
            super(properties(), RestClient.builder());
        }

        @Override
        public void reportResult(JudgeResultDto result) {
            attempts.incrementAndGet();
            if (permanentFailure) {
                throw new JudgeApiException("400 BAD_REQUEST", false);
            }
            if (transientFailures.getAndDecrement() > 0) {
                throw new JudgeApiException("503 SERVICE_UNAVAILABLE", true);
            }
            sent.add(result);
        }
    }

    private static JudgeResultDto result(long submissionId, Verdict verdict) {
        return new JudgeResultDto(submissionId, 1, verdict,
                verdict.isAccepted() ? 100 : 0, 100,
                verdict.isAccepted() ? null : 1, 3, 23, 8192, null, null,
                "may-test", new BigDecimal("1.000"), Instant.now(), List.of());
    }

    private static WorkerProperties properties() {
        return dev.oj.worker.WorkerFixtures.properties(
                java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "oj-worker-test"),
                Duration.ofMillis(5), Duration.ofMillis(20));
    }

    private static void waitUntil(java.util.function.BooleanSupplier condition)
            throws InterruptedException {
        for (int i = 0; i < 200 && !condition.getAsBoolean(); i++) {
            Thread.sleep(10);
        }
        assertThat(condition.getAsBoolean())
                .as("điều kiện không xảy ra trong 2 giây").isTrue();
    }
}
