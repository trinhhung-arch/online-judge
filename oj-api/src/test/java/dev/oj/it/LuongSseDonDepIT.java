package dev.oj.it;

import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import dev.oj.platform.ops.OpsDashboardController;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.search.Search;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.withinPercentage;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"oj.sse.timeout=8s", "oj.sse.heartbeat=300ms",
                "oj.datasource.app.maximum-pool-size=2", "oj.datasource.judge.maximum-pool-size=2"})
@DirtiesContext
class LuongSseDonDepIT extends PostgresIT {

    private static final long GIU_MS = 3_000;

    @LocalServerPort int port;

    @Value("${oj.sse.timeout}") Duration hanLuong;

    @Autowired SubmitSolutionUseCase submitSolution;
    @Autowired ApplicationContext ctx;
    @Autowired MeterRegistry metrics;
    @Autowired OpsDashboardController bangDieuKhien;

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

    @Test
    @DisplayName("★ FR-ADM-04 · hai luồng mở lâu không làm ô \"API p95\" nhảy theo; đường dẫn API thường vẫn được tính")
    void luong_khong_tinh_vao_api_p95() throws Exception {
        long baiNop = nop();
        Instant bayGio = Instant.now();
        long kyThi = new DuLieuBang(ctx).kyThi("ICPC", bayGio, bayGio.plusSeconds(3600), null, true);
        String goc = "http://localhost:" + port;
        Search.in(metrics).tagKeys("uri").timers().forEach(metrics::remove);

        try (LuongSse bai = moLuong(baiNop);
             LuongSse bang = new LuongSse(URI.create(goc + "/api/v1/contests/" + kyThi
                     + "/standings/stream"), bearerDev())) {
            bai.awaitLineContaining("QUEUED");
            bang.awaitLineContaining("\"contestId\":" + kyThi);
            RestClient.create(goc).get().uri("/api/v1/status").retrieve().toBodilessEntity();
            Thread.sleep(GIU_MS);
        }
        for (String uri : List.of("/api/v1/submissions/{id}/stream",
                "/api/v1/contests/{contestId}/standings/stream")) {
            DiemHenSql.cho(() -> Search.in(metrics).tag("uri", uri).timers().stream()
                    .anyMatch(t -> t.max(TimeUnit.MILLISECONDS) >= GIU_MS));
        }

        double thuong = metrics.get("http.server.requests").tag("uri", "/api/v1/status").timer()
                .max(TimeUnit.MILLISECONDS);
        try (var admin = GiaLapDanhTinh.dongVai(ADMIN_ID, "admin", Role.ADMIN)) {
            assertThat((double) bangDieuKhien.doc().get("apiP95Ms"))
                    .as("thời gian một luồng còn mở không phải độ trễ của API")
                    .isCloseTo(thuong, withinPercentage(20));
        }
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
