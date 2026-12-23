package dev.oj.worker.compile;

import dev.oj.contract.CheckerType;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.ScoringMode;
import dev.oj.contract.Sha256;
import dev.oj.contract.TestcaseMetaDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class CompileCacheTest {

    private static final String MA = "int main(){return 0;}";
    private static final String LENH = "g++ -O2 -o {bin} {src}";

    @TempDir
    Path root;

    private static JudgeJobDto bai(String ma, String ngonNgu, String bienDich) {
        return JudgeJobDto.builder()
                .submission(101, 1)
                .traceId("trace-test")
                .language(ngonNgu, bienDich, "{bin}")
                .compileLimits(20_000, 524_288)
                .runLimitsOnReferenceHost(1_000, 65_536, 65_536)
                .source("Main.cpp", ma, Sha256.hexOf(ma))
                .checker(CheckerType.TOKEN, null)
                .scoring(ScoringMode.ALL_OR_NOTHING, 100)
                .testdata(1, "d".repeat(64), List.of(new TestcaseMetaDto(1, false, "a".repeat(64), "b".repeat(64), null)))
                .build();
    }

    @Test
    @DisplayName("★ BM-85 · khoá cache biên dịch luôn là 64 ký tự hex dù ngôn ngữ hay lệnh chứa ../ — tệp chạy không bao giờ được ghi ra ngoài thư mục cache")
    void khoa_khong_thoat_thu_muc() throws Exception {
        Path trong = Files.createDirectory(root.resolve("binaries"));
        CompileCache cache = new CompileCache(trong, Long.MAX_VALUE);
        for (JudgeJobDto job : List.of(bai(MA, "../../thoat", LENH), bai(MA, "cpp20", "../../../thoat"),
                bai("../../../thoat", "/etc/cron.d/x", LENH))) {
            cache.store(job.compileCacheKey(), "nhi-phan".getBytes(StandardCharsets.UTF_8));

            assertThat(job.compileCacheKey()).matches("[0-9a-f]{64}");
            assertThat(cache.find(job.compileCacheKey())).isPresent();
        }
        try (Stream<Path> s = Files.list(root)) {
            assertThat(s.toList()).containsExactly(trong);
        }
    }

    @Test
    @DisplayName("★ BM-85 · khác mã nguồn một ký tự, khác ngôn ngữ, hay khác lệnh biên dịch → khoá khác: không ai được chấm bằng tệp chạy của bài khác")
    void khoa_phu_thuoc_du_ba_thu() {
        assertThat(Stream.of(bai(MA, "cpp20", LENH), bai(MA + " ", "cpp20", LENH), bai(MA, "cpp17", LENH),
                bai(MA, "cpp20", LENH + " -g")).map(JudgeJobDto::compileCacheKey).distinct()).hasSize(4);
        assertThat(bai(MA, "cpp20", LENH).compileCacheKey()).isEqualTo(bai(MA, "cpp20", LENH).compileCacheKey());
    }

    @Test
    @DisplayName("★ BM-89 · in cả việc chấm và kết quả ra log cũng không lộ mã nguồn, log biên dịch, thông điệp chạy hay hash của đáp án")
    void to_string_khong_lo() {
        var ketQua = JudgeResultDto.compileError(101, 1, 100, "may", BigDecimal.ONE, Instant.EPOCH, "MOC-LOG-BIEN-DICH");

        assertThat(bai("/* MOC-NGUON */" + MA, "cpp20", LENH).toString() + ketQua)
                .contains("submissionId=101").doesNotContain("MOC-", "a".repeat(64), "b".repeat(64));
    }
}
