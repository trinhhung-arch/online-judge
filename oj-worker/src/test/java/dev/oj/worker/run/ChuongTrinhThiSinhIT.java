package dev.oj.worker.run;

import dev.oj.contract.CheckerType;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.ScoringMode;
import dev.oj.contract.Sha256;
import dev.oj.contract.TestcaseMetaDto;
import dev.oj.contract.Verdict;
import dev.oj.worker.WorkerFixtures;
import dev.oj.worker.calibration.HostBenchmark;
import dev.oj.worker.client.JudgeApiClient;
import dev.oj.worker.compile.Compiler;
import dev.oj.worker.config.WorkerProperties;
import dev.oj.worker.pipeline.JobExecutor;
import dev.oj.worker.pipeline.SlotPool;
import dev.oj.worker.report.BatchReporter;
import dev.oj.worker.testdata.ContentAddressedCache;
import dev.oj.worker.testdata.LocalDirectoryTestdataSource;
import dev.oj.worker.testdata.TestdataFetcher;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

// Mỗi tệp trong resources/thi-sinh là một ca: <tên>.<verdict mong đợi>.<cpp|py>, đề là A + B với input "3 4".
// Hai verdict nối bằng "-" là bài chạy khác nhau theo chip: x86 (CI) trước, ARM (máy chấm) sau.
@DisplayName("Chương trình thí sinh hay viết")
class ChuongTrinhThiSinhIT {

    private static final String DE_BAI = "3 4\n";
    private static final String DAP_AN = "7\n";
    private static final boolean ARM = System.getProperty("os.arch").equals("aarch64");

    // Lấy lệnh biên dịch thẳng từ seed của oj-api: chép tay thì seed mất một cờ mà bộ này vẫn xanh.
    private static final Path SEED = Path.of("..", "oj-api", "src", "main", "resources", "db", "migration",
            "R__seed_du_lieu_tham_chieu.sql");

    @TempDir
    static Path work;

    private static IsolateJudgeRunner runner;
    private static String lenhBienDich;

    @BeforeAll
    static void dungMayCham() throws Exception {
        var cauHinh = new WorkerProperties("may-test", "amd64", 1, Duration.ofSeconds(120), Duration.ofSeconds(30),
                Duration.ofMillis(10), Duration.ofMillis(200), Duration.ofSeconds(5), Duration.ofMillis(5),
                Duration.ofMillis(50), "http://localhost:8080", "x".repeat(32), new BigDecimal("1.000"),
                WorkerFixtures.sandbox(work, 940));
        WorkerFixtures.requireIsolate(cauHinh.sandbox().isolateBinary());

        Path kho = work.resolve("testdata-store");
        var cache = new ContentAddressedCache(kho, Long.MAX_VALUE);
        for (String noiDung : List.of(DE_BAI, DAP_AN)) {
            cache.store(Sha256.hexOf(noiDung), noiDung.getBytes(StandardCharsets.UTF_8));
        }
        var testdata = new TestdataFetcher(new LocalDirectoryTestdataSource(kho), cauHinh);
        var doMay = new HostBenchmark(cauHinh, null);
        var baoCao = new BatchReporter(new JudgeApiClient(cauHinh, RestClient.builder()), cauHinh);
        runner = new IsolateJudgeRunner(new JobExecutor(cauHinh, new SlotPool(cauHinh), new Compiler(cauHinh),
                new TestRunner(cauHinh, testdata), doMay, baoCao), cauHinh, doMay);
        lenhBienDich = Files.readAllLines(SEED).stream().map(String::strip).filter(d -> d.startsWith("'g++ "))
                .map(d -> d.split("'")[1]).findFirst().orElseThrow();
    }

    static Stream<Path> cacBai() throws Exception {
        return Files.list(Path.of(ChuongTrinhThiSinhIT.class.getResource("/thi-sinh").toURI())).sorted();
    }

    @ParameterizedTest(name = "★ CT · {0}")
    @MethodSource("cacBai")
    void dung_verdict(Path tep) throws Exception {
        String[] ten = tep.getFileName().toString().split("\\.");
        String[] mongDoi = ten[1].split("-");
        assertThat(cham(ten[2], Files.readString(tep)))
                .isEqualTo(Verdict.valueOf(mongDoi[ARM ? mongDoi.length - 1 : 0]));
    }

    @Test
    @DisplayName("★ CT · soạn trên Windows: xuống dòng CRLF, có hay không có BOM ở đầu tệp, cả C++ lẫn Python đều AC")
    void soan_tren_windows() {
        String cpp = "#include <iostream>\r\nint main() {\r\nint a, b; std::cin >> a >> b; std::cout << a + b;\r\n}\r\n";
        String py = "a, b = map(int, input().split())\r\nif a:\r\n    print(a + b)\r\n";
        for (String dau : List.of("", "\uFEFF")) {
            assertThat(cham("cpp", dau + cpp)).isEqualTo(Verdict.AC);
            assertThat(cham("py", dau + py)).isEqualTo(Verdict.AC);
        }
    }

    private static Verdict cham(String duoi, String ma) {
        var job = JudgeJobDto.builder().submission(101, 1).traceId("trace-ct");
        if (duoi.equals("cpp")) {
            job.language("cpp20", lenhBienDich, "{bin}");
        } else {
            job.language("py311", null, "python3 {src}");
        }
        return runner.run(job.compileLimits(20_000, 524_288)
                .runLimitsOnReferenceHost(1_000, 65_536, 65_536)
                .source("Main." + duoi, ma, Sha256.hexOf(ma))
                .checker(CheckerType.TOKEN, null)
                .scoring(ScoringMode.ALL_OR_NOTHING, 100)
                .testdata(1, Sha256.hexOf("manifest"),
                        List.of(new TestcaseMetaDto(1, false, Sha256.hexOf(DE_BAI), Sha256.hexOf(DAP_AN), null)))
                .build()).verdict();
    }
}
