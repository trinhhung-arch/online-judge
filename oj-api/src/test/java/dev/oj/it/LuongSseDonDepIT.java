package dev.oj.it;

import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;

import java.net.URI;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"oj.sse.timeout=8s", "oj.sse.heartbeat=300ms",
                "oj.datasource.app.maximum-pool-size=2", "oj.datasource.judge.maximum-pool-size=2"})
@DirtiesContext
class LuongSseDonDepIT extends PostgresIT {

    @LocalServerPort int port;

    @Value("${oj.sse.timeout}") Duration hanLuong;

    @Autowired SubmitSolutionUseCase submitSolution;

    @Test
    @DisplayName("★ TD-07 · luồng sống quá hạn → server đóng luồng và gỡ đăng ký Redis")
    void het_han_thi_go_dang_ky() throws Exception {
        long id = nop();
        try (LuongSse luong = moLuong(id)) {
            choSoNguoiNghe(id, 1);
            luong.awaitClosed();
            choSoNguoiNghe(id, 0);
        }
    }

    @Test
    @DisplayName("★ TD-07 · client ngắt giữa chừng → nhịp ping phát hiện và gỡ đăng ký Redis, không đợi luồng hết hạn")
    void client_ngat_thi_go_dang_ky() throws Exception {
        long id = nop();
        long batDau = System.nanoTime();
        try (LuongSse luong = moLuong(id)) {
            choSoNguoiNghe(id, 1);
            assertThat(luong).isNotNull();
        }

        choSoNguoiNghe(id, 0);
        assertThat(Duration.ofNanos(System.nanoTime() - batDau))
                .as("quá hạn luồng thì không phân biệt được ai đã gỡ").isLessThan(hanLuong);
    }

    private long nop() {
        return submitSolution.submit(new SubmitSolutionUseCase.Command(
                PROBLEM_ID, "cpp20", "// EXPECT: AC\nint main(){}")).submissionId();
    }

    private LuongSse moLuong(long id) throws Exception {
        return new LuongSse(URI.create(
                "http://localhost:" + port + "/api/v1/submissions/" + id + "/stream"), bearerDev());
    }

    private static void choSoNguoiNghe(long id, int so) throws Exception {
        String kenh = "oj:submission:" + id;
        String thay = "";
        for (int i = 0; i < 100 && !thay.endsWith("\n" + so); i++) {
            Thread.sleep(50);
            thay = REDIS.execInContainer("redis-cli", "PUBSUB", "NUMSUB", kenh).getStdout().trim();
        }
        assertThat(thay).as("số đăng ký Redis của kênh — sót lại là rò rỉ").isEqualTo(kenh + "\n" + so);
    }
}
