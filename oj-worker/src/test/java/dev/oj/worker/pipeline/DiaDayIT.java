package dev.oj.worker.pipeline;

import dev.oj.contract.Verdict;
import dev.oj.worker.ApiGia;
import dev.oj.worker.WorkerFixtures;
import dev.oj.worker.run.JudgeRunner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.util.FileSystemUtils;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cần một ổ đĩa thật nhỏ để làm đầy, nên chỉ chạy khi có {@code -Doj.test.dia-nho}: thư mục gốc của một tmpfs 2 MB.
 * CI không có quyền gắn ổ nên bỏ qua lớp này.
 */
@EnabledIfSystemProperty(named = "oj.test.dia-nho", matches = ".+")
@DisplayName("Đĩa máy chấm đầy")
class DiaDayIT {

    private static final Path ISOLATE = Path.of("/usr/local/bin/isolate");

    private final Path dia = Path.of(System.getProperty("oj.test.dia-nho", ".")).resolve("cache");
    private JudgeRunner may;

    @BeforeEach
    void lapMay() throws IOException {
        WorkerFixtures.requireIsolate(ISOLATE);
        FileSystemUtils.deleteRecursively(dia);
        may = WorkerFixtures.mayCham(WorkerFixtures.properties(WorkerFixtures.sandbox(dia, 960, ISOLATE,
                DataSize.ofMegabytes(100), 0), 1, Duration.ZERO), new ApiGia());
    }

    @AfterEach
    void traLaiDia() throws IOException {
        FileSystemUtils.deleteRecursively(dia);
    }

    @Test
    @DisplayName("★ DY-01 · không còn chỗ để lưu bộ test: IE chứ không đoán verdict; có chỗ trở lại thì chấm đúng ngay, không cần khởi động lại")
    void het_cho_luu_bo_test() throws IOException {
        Path chiemCho = lamDay();
        assertThat(cham()).isEqualTo(Verdict.IE);

        Files.delete(chiemCho);
        assertThat(cham()).isEqualTo(Verdict.AC);
    }

    private Verdict cham() {
        return may.run(WorkerFixtures.bai(1, "Main.py", "a, b = map(int, input().split())\nprint(a + b)", 1_000))
                .verdict();
    }

    private Path lamDay() throws IOException {
        Path tep = dia.resolve("chiem-cho");
        try (OutputStream ra = Files.newOutputStream(tep)) {
            while (true) {
                ra.write(new byte[4_096]);
            }
        } catch (IOException hetCho) {
            return tep;
        }
    }
}
