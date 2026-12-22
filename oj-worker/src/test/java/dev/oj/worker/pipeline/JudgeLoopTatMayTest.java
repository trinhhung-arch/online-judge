package dev.oj.worker.pipeline;

import dev.oj.contract.CheckerType;
import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.ScoringMode;
import dev.oj.contract.Sha256;
import dev.oj.contract.TestcaseMetaDto;
import dev.oj.worker.WorkerFixtures;
import dev.oj.worker.calibration.HostBenchmark;
import dev.oj.worker.client.JudgeApiClient;
import dev.oj.worker.client.JudgeDoorbell;
import dev.oj.worker.client.ResultBuffer;
import dev.oj.worker.config.WorkerProperties;
import dev.oj.worker.run.IsolateJudgeRunner;
import dev.oj.worker.sandbox.SandboxException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class JudgeLoopTatMayTest {

    private static final WorkerProperties PROPS = WorkerFixtures.properties(
            Path.of(System.getProperty("java.io.tmpdir"), "oj-worker-test"));

    @Test
    @DisplayName("★ R1 · tắt worker khi bài còn đang chấm → không gửi IE, để reaper giao lại")
    void bai_dang_cham_khong_thanh_ie() throws Exception {
        var api = new ApiGia();
        var benchmark = new HostBenchmark(PROPS, api);
        var luongCham = new CompletableFuture<Thread>();
        JobExecutor dangCham = new JobExecutor(PROPS, null, null, null, benchmark, null) {
            @Override
            public JudgeResultDto execute(JudgeJobDto job, String sourceFileName, Instant startedAt) {
                luongCham.complete(Thread.currentThread());
                try {
                    Thread.sleep(60_000);
                    throw new AssertionError("phải bị ngắt trước đó");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new SandboxException("Bị ngắt khi đang chạy isolate box", e);
                }
            }
        };

        try (var buffer = new ResultBuffer(api, PROPS)) {
            var loop = new JudgeLoop(api, new IsolateJudgeRunner(dangCham, PROPS, benchmark), buffer,
                    new JudgeDoorbell(), PROPS);
            loop.start();
            Thread slot = luongCham.get(5, TimeUnit.SECONDS);
            loop.stop();
            slot.join(5_000);

            assertThat(slot.isAlive()).isFalse();
            buffer.submit(ketQuaMoc());
            assertThat(api.daNhan.poll(5, TimeUnit.SECONDS)).extracting(JudgeResultDto::submissionId)
                    .as("kết quả đầu tiên API nhận được phải là bài mốc, không phải IE của bài bị cắt")
                    .isEqualTo(999L);
        }
    }

    private static JudgeResultDto ketQuaMoc() {
        return JudgeResultDto.internalError(999L, 1, PROPS.hostName(), PROPS.hostFactor(),
                Instant.now(), "moc");
    }

    private static JudgeJobDto job() {
        String source = "int main(){}";
        String sha = Sha256.hexOf(source);
        return JudgeJobDto.builder()
                .submission(101L, 1)
                .traceId("trace-test")
                .language("cpp20", "g++ -O2 -o {bin} {src}", "{bin}")
                .runLimitsOnReferenceHost(1000, 262_144, 65_536)
                .source("Main.cpp", source, sha)
                .checker(CheckerType.TOKEN, null)
                .scoring(ScoringMode.ALL_OR_NOTHING, 100)
                .testdata(1, sha, List.of(new TestcaseMetaDto(1, false, sha, sha, null)))
                .build();
    }

    private static final class ApiGia extends JudgeApiClient {

        final BlockingQueue<JudgeResultDto> daNhan = new LinkedBlockingQueue<>();
        private final AtomicBoolean daGiao = new AtomicBoolean();

        ApiGia() {
            super(PROPS, RestClient.builder());
        }

        @Override
        public Optional<JudgeJobDto> claim(ClaimRequestDto request) {
            return daGiao.compareAndSet(false, true) ? Optional.of(job()) : Optional.empty();
        }

        @Override
        public void reportResult(JudgeResultDto result) {
            daNhan.add(result);
        }
    }
}
