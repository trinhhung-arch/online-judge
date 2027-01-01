package dev.oj.worker.client;

import com.sun.net.httpserver.HttpServer;
import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.HostBenchmarkDto;
import dev.oj.contract.JudgeProgressDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.worker.WorkerFixtures;
import dev.oj.worker.client.JudgeApiClient.JudgeApiException;
import dev.oj.worker.config.WorkerProperties;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class JudgeApiClientMatKetNoiTest {

    private static final Duration HAN = Duration.ofMillis(300);

    private final List<AutoCloseable> dong = new ArrayList<>();

    @AfterEach
    void dongHet() throws Exception {
        for (AutoCloseable c : dong) {
            c.close();
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ NC-01 · API hỏng kiểu nào thì worker thử lại, kiểu nào thì bỏ; tiến độ và phép đo máy hỏng thì không cản việc chấm")
    @CsvSource({"không nối được, true", "nhận kết nối rồi im lặng, true", "500, true", "503, true",
            "400, false", "401, false", "404, false"})
    void thu_lai_hay_bo(String kieu, boolean thuLai) throws Exception {
        JudgeApiClient client = client(cong(kieu));
        List<ThrowingCallable> baLoiGoi = List.of(
                () -> client.claim(ClaimRequestDto.single("may-test", "amd64")),
                () -> client.fetchTestdata("a".repeat(64)),
                () -> client.reportResult(new JudgeResultDto(1, 1, Verdict.AC, 100, 100, null, 1, 5, 1024, null, null,
                        "may-test", BigDecimal.ONE, Instant.EPOCH, List.of())));

        long batDau = System.nanoTime();
        for (ThrowingCallable goi : baLoiGoi) {
            assertThat(catchThrowableOfType(JudgeApiException.class, goi).retryable()).isEqualTo(thuLai);
        }
        assertThatCode(() -> client.reportProgress(new JudgeProgressDto(1, 1, 1, 1, 1,
                List.of(new JudgeProgressDto.TestOutcome(1, Verdict.AC, 5, 1024))))).doesNotThrowAnyException();
        assertThatCode(() -> client.reportBenchmark(new HostBenchmarkDto("may-test", "amd64", Instant.EPOCH, 461,
                BigDecimal.ONE, true, null))).doesNotThrowAnyException();

        assertThat(Duration.ofNanos(System.nanoTime() - batDau))
                .as("năm lời gọi, không lời nào treo quá request-timeout").isLessThan(HAN.multipliedBy(5).plusSeconds(5));
    }

    private int cong(String kieu) throws IOException {
        InetAddress may = InetAddress.getLoopbackAddress();
        if (kieu.startsWith("nhận")) {
            var nghe = new ServerSocket(0, 50, may);
            dong.add(nghe);
            return nghe.getLocalPort();
        }
        if (kieu.startsWith("không")) {
            try (var nghe = new ServerSocket(0, 50, may)) {
                return nghe.getLocalPort();
            }
        }
        HttpServer server = HttpServer.create(new InetSocketAddress(may, 0), 0);
        server.createContext("/", x -> {
            x.sendResponseHeaders(Integer.parseInt(kieu), -1);
            x.close();
        });
        server.start();
        dong.add(() -> server.stop(0));
        return server.getAddress().getPort();
    }

    private static JudgeApiClient client(int cong) {
        WorkerProperties g = WorkerFixtures.properties(Path.of("/tmp/oj-test-cache"));
        return new JudgeApiClient(new WorkerProperties(g.hostName(), g.arch(), g.slots(), g.lease(), g.progressInterval(),
                g.idlePoll(), g.shutdownGrace(), HAN, g.resultRetryMin(), g.resultRetryMax(),
                "http://127.0.0.1:" + cong, g.internalSecret(), g.hostFactor(), g.sandbox()), RestClient.builder());
    }
}
