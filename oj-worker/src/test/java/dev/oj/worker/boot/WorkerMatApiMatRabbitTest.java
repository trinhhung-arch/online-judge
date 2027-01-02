package dev.oj.worker.boot;

import com.sun.net.httpserver.HttpServer;
import dev.oj.contract.JudgeEndpoints;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.worker.OjWorkerApplication;
import dev.oj.worker.WorkerFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BooleanSupplier;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerMatApiMatRabbitTest {

    private static final InetAddress MAY = InetAddress.getLoopbackAddress();

    private final JsonMapper json = JsonMapper.builder().build();
    private final Queue<JudgeJobDto> hangDoi = new ConcurrentLinkedQueue<>();
    private final Map<Long, Verdict> daNhan = new ConcurrentHashMap<>();

    @Test
    @DisplayName("★ NC-04 · không có RabbitMQ, còn API bật sau worker rồi chết rồi sống lại: worker vẫn lên và chấm đủ, không mất bài nào")
    void cham_du_du_rabbit_chet_va_api_len_xuong() throws Exception {
        int cong = congTrong();
        try (ConfigurableApplicationContext worker = batWorker(cong)) {
            assertThat(worker.isRunning()).isTrue();

            xepHang(1, 10);
            HttpServer api = batApi(cong);
            cho(() -> daNhan.size() == 10);

            api.stop(0);
            xepHang(11, 20);
            Thread.sleep(300);
            assertThat(daNhan).hasSize(10);

            api = batApi(cong);
            cho(() -> daNhan.size() == 20);
            api.stop(0);
        }
        assertThat(daNhan.values()).containsOnly(Verdict.AC);
    }

    private static ConfigurableApplicationContext batWorker(int congApi) throws IOException {
        return new SpringApplicationBuilder(OjWorkerApplication.class)
                .web(WebApplicationType.NONE)
                .run("--oj.worker.rabbit.enabled=true",
                        "--spring.rabbitmq.host=127.0.0.1",
                        "--spring.rabbitmq.port=" + congTrong(),
                        "--oj.worker.sandbox.enabled=false",
                        "--oj.worker.slots=2",
                        "--oj.worker.api-base-url=http://127.0.0.1:" + congApi,
                        "--oj.worker.idle-poll=20ms",
                        "--oj.worker.result-retry-min=20ms",
                        "--oj.worker.shutdown-grace=200ms",
                        "--oj.worker.internal-secret=" + "x".repeat(32));
    }

    private HttpServer batApi(int cong) throws IOException {
        HttpServer api = HttpServer.create(new InetSocketAddress(MAY, cong), 0);
        api.createContext(JudgeEndpoints.CLAIM, x -> {
            JudgeJobDto bai = hangDoi.poll();
            x.getResponseHeaders().add("Content-Type", "application/json");
            byte[] than = bai == null ? new byte[0] : json.writeValueAsBytes(bai);
            x.sendResponseHeaders(bai == null ? 204 : 200, bai == null ? -1 : than.length);
            x.getResponseBody().write(than);
            x.close();
        });
        api.createContext(JudgeEndpoints.RESULT, x -> {
            JudgeResultDto kq = json.readValue(x.getRequestBody().readAllBytes(), JudgeResultDto.class);
            daNhan.put(kq.submissionId(), kq.verdict());
            x.sendResponseHeaders(204, -1);
            x.close();
        });
        api.start();
        return api;
    }

    private void xepHang(long tu, long den) {
        LongStream.rangeClosed(tu, den).forEach(id ->
                hangDoi.add(WorkerFixtures.bai(id, "Main.py", "# EXPECT: AC\nprint(7)", 1_000)));
    }

    private static int congTrong() throws IOException {
        try (var nghe = new ServerSocket(0, 50, MAY)) {
            return nghe.getLocalPort();
        }
    }

    private static void cho(BooleanSupplier xong) throws InterruptedException {
        for (int i = 0; !xong.getAsBoolean(); i++) {
            assertThat(i).as("chờ quá 15 giây").isLessThan(1_500);
            Thread.sleep(10);
        }
    }
}
