package dev.oj.worker;

import dev.oj.contract.CheckerType;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.ScoringMode;
import dev.oj.contract.Sha256;
import dev.oj.contract.TestcaseMetaDto;
import dev.oj.worker.calibration.HostBenchmark;
import dev.oj.worker.client.JudgeApiClient;
import dev.oj.worker.compile.Compiler;
import dev.oj.worker.config.WorkerProperties;
import dev.oj.worker.config.WorkerProperties.Sandbox;
import dev.oj.worker.pipeline.JobExecutor;
import dev.oj.worker.pipeline.SlotPool;
import dev.oj.worker.report.BatchReporter;
import dev.oj.worker.run.IsolateJudgeRunner;
import dev.oj.worker.run.TestRunner;
import dev.oj.worker.testdata.ApiTestdataSource;
import dev.oj.worker.testdata.TestdataFetcher;
import org.springframework.util.unit.DataSize;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

public final class WorkerFixtures {

    private WorkerFixtures() {
    }

    public static Sandbox sandbox(Path cacheDir) {
        return sandbox(cacheDir, 900);
    }

    public static Sandbox sandbox(Path cacheDir, int firstBoxId) {
        return new Sandbox(
                true,
                Path.of("/usr/local/bin/isolate"),
                Path.of("/var/local/lib/isolate"),
                firstBoxId,
                Duration.ofSeconds(10),
                List.of("/usr/bin", "/bin"),
                new Sandbox.Compile(64, 256, DataSize.ofMegabytes(64), DataSize.ofKilobytes(32),
                        Path.of("/opt/oj/pch")),
                new Sandbox.Run(Duration.ofMillis(500), 1, 64,
                        DataSize.ofMegabytes(1), DataSize.ofKilobytes(8),
                        List.of("/proc", "/tmp")),
                new Sandbox.Cache(cacheDir, DataSize.ofGigabytes(2)),
                new Sandbox.Benchmark(Duration.ofMinutes(15), 3, 0, 8.0));
    }

    public static WorkerProperties properties(Path cacheDir) {
        return properties(cacheDir, Duration.ofMillis(5), Duration.ofMillis(50));
    }

    public static WorkerProperties properties(Path cacheDir, Duration retryMin, Duration retryMax) {
        return new WorkerProperties("may-test", "arm64", 6,
                Duration.ofSeconds(120), Duration.ofSeconds(30), Duration.ofMillis(10),
                Duration.ofMillis(200),
                Duration.ofSeconds(5), retryMin, retryMax,
                "http://localhost:8080", "x".repeat(32), new BigDecimal("1.000"),
                sandbox(cacheDir));
    }

    public static Sandbox sandbox(Path cacheDir, int firstBoxId, Path isolate, DataSize tranCache, int mocCpuMs) {
        Sandbox g = sandbox(cacheDir, firstBoxId);
        return new Sandbox(true, isolate, g.boxRoot(), firstBoxId, g.watchdogSlack(), g.programPath(), g.compile(),
                g.run(), new Sandbox.Cache(cacheDir, tranCache),
                new Sandbox.Benchmark(g.benchmark().interval(), g.benchmark().samples(), mocCpuMs, 8.0));
    }

    public static WorkerProperties properties(Sandbox sandbox, int slots, Duration anHan) {
        WorkerProperties g = properties(sandbox.cache().dir());
        return new WorkerProperties(g.hostName(), g.arch(), slots, g.lease(), g.progressInterval(), g.idlePoll(), anHan,
                g.requestTimeout(), g.resultRetryMin(), g.resultRetryMax(), g.apiBaseUrl(), g.internalSecret(),
                g.hostFactor(), sandbox);
    }

    /** Đường chấm thật, lắp như lúc chạy: tải bộ test qua {@code api}, biên dịch và chạy bằng isolate. */
    public static IsolateJudgeRunner mayCham(WorkerProperties p, JudgeApiClient api) {
        var doMay = new HostBenchmark(p, null);
        return new IsolateJudgeRunner(new JobExecutor(p, new SlotPool(p), new Compiler(p),
                new TestRunner(p, new TestdataFetcher(new ApiTestdataSource(api), p)), doMay, new BatchReporter(api, p)),
                p, doMay);
    }

    /** Bài C++ hoặc Python (theo đuôi tệp) cho đề cộng hai số, hai test; {@link ApiGia} có sẵn bộ test ấy. */
    public static JudgeJobDto bai(long id, String tep, String ma, int gioiHanMs) {
        boolean cpp = tep.endsWith(".cpp");
        return JudgeJobDto.builder()
                .submission(id, 1)
                .traceId("trace-" + id)
                .language(cpp ? "cpp20" : "py311", cpp ? "g++ -std=gnu++20 -O2 -pipe -static -o {bin} {src}" : null,
                        cpp ? "{bin}" : "python3 {src}")
                .compileLimits(20_000, 524_288)
                .runLimitsOnReferenceHost(gioiHanMs, 65_536, 65_536)
                .source(tep, ma, Sha256.hexOf(ma))
                .checker(CheckerType.TOKEN, null)
                .scoring(ScoringMode.ALL_OR_NOTHING, 100)
                .testdata(1, Sha256.hexOf("manifest"), List.of(
                        new TestcaseMetaDto(1, true, Sha256.hexOf("3 4\n"), Sha256.hexOf("7\n"), null),
                        new TestcaseMetaDto(2, false, Sha256.hexOf("20 22\n"), Sha256.hexOf("42\n"), null)))
                .build();
    }

    public static void requireIsolate(java.nio.file.Path isolateBinary) {
        if (java.nio.file.Files.isExecutable(isolateBinary)) {
            return;
        }
        boolean linux = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT)
                .contains("linux");
        if (!linux) {
            org.junit.jupiter.api.Assumptions.abort("isolate chỉ chạy trên Linux; máy này là "
                    + System.getProperty("os.name") + ". Sandbox được kiểm trong CI Linux.");
        }
        throw new AssertionError(
                "Không tìm thấy " + isolateBinary + " trên một máy Linux. Bộ 14 test tấn công "
                        + "KHÔNG được phép skip — chạy scripts/build-isolate.sh trước. "
                        + "Xem docs/build-order.md Bước 2.1.");
    }
}
