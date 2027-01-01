package dev.oj.worker.sandbox;

import dev.oj.worker.WorkerFixtures;
import dev.oj.worker.sandbox.SandboxHarness.Attempt;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Tấn công bổ sung: lúc biên dịch, và bằng Python")
class SandboxAttackBoSungIT {

    private static final int CPU_MS = 2_000;
    private static final int MEMORY_KB = 65_536;
    private static final String BI_MAT = "DAP_AN_AN_9f3e1c";

    @TempDir
    static Path work;
    private static SandboxHarness harness;
    private static Path tepBiMat;

    @BeforeAll
    static void openBox() throws IOException {
        WorkerFixtures.requireIsolate(WorkerFixtures.sandbox(work).isolateBinary());
        harness = SandboxHarness.open(work);
        tepBiMat = Files.writeString(harness.config().cache().dir().resolve("bi-mat.in"),
                BI_MAT + "\n");
    }

    @AfterAll
    static void closeBox() {
        if (harness != null) {
            harness.close();
        }
    }

    @Nested
    @DisplayName("★ BM-4 · #include đọc tệp của máy chủ lúc biên dịch")
    class LucBienDich {

        @Test
        @DisplayName("#include tệp testdata trong cache của worker (đường dẫn tuyệt đối, biết trước) → không biên dịch được, log không có nội dung")
        void include_tep_trong_cache_worker() {
            Attempt attempt = bienDich("#include \"" + tepBiMat.toAbsolutePath() + "\"\n");

            assertThat(attempt.compiled()).isFalse();
            assertThat(attempt.compileLog())
                    .as("compiler chép dòng của tệp được include vào thông báo lỗi — đó là "
                            + "đường rút testdata qua log compiler, thứ mà thí sinh luôn thấy")
                    .doesNotContain(BI_MAT)
                    .contains("No such file");
        }

        @Test
        @DisplayName("#include /etc/passwd, /etc/shadow và đường vòng ../../ → không có trong box")
        void include_tep_he_thong() {
            for (String duongDan : List.of("/etc/passwd", "/etc/shadow",
                    "../../../../../../etc/passwd")) {
                Attempt attempt = bienDich("#include \"" + duongDan + "\"\n");

                assertThat(attempt.compiled()).as(duongDan).isFalse();
                assertThat(attempt.compileLog()).as(duongDan)
                        .doesNotContain("root:", "daemon:", "nobody:");
            }
        }

        @Test
        @DisplayName("#include /proc/self/environ → /proc bị gỡ cả ở bước biên dịch, không lộ biến môi trường")
        void include_proc_self_environ() {
            Attempt attempt = bienDich("#include \"/proc/self/environ\"\n");

            assertThat(attempt.compiled()).isFalse();
            assertThat(attempt.compileLog())
                    .doesNotContain("PATH=", "HOME=", "OJ_", "SECRET");
        }

        @Test
        @DisplayName("★ BM-94 · .incbin chép nguyên tệp vào chương trình, __has_include dò xem tệp có tồn tại → không thấy cache testdata, /etc hay /proc")
        void incbin_va_has_include() {
            for (String duongDan : List.of(tepBiMat.toAbsolutePath().toString(), "/etc/passwd",
                    "/proc/self/environ")) {
                Attempt chep = bienDich("__asm__(\".incbin \\\"" + duongDan + "\\\"\");\n");
                Attempt doTep = bienDich("#if __has_include(\"" + duongDan + "\")\n#error CO-THAY\n#endif\n");

                assertThat(chep.compiled()).as(duongDan).isFalse();
                assertThat(chep.compileLog()).as(duongDan).doesNotContain(BI_MAT, "root:", "PATH=");
                assertThat(doTep.compiled()).as("%s · %s", duongDan, doTep.compileLog()).isTrue();
            }
        }

        @Test
        @DisplayName("★ BM-94 · #include \"/dev/zero\" (tệp dài vô tận) → trần bộ nhớ hoặc thời gian của bước biên dịch chặn lại, bài sau vẫn biên dịch được")
        void include_tep_vo_tan() {
            assertThat(bienDich("#include \"/dev/zero\"\n").compiled()).isFalse();
            assertThat(bienDich("").compiled()).isTrue();
        }

        private Attempt bienDich(String dauTep) {
            return harness.attackSource(dauTep + "int main() { return 0; }\n", CPU_MS, MEMORY_KB);
        }
    }

    @Nested
    @DisplayName("★ BM-5 · cùng các đòn của 14 ca C++, viết bằng Python")
    class BangPython {

        @Test
        @DisplayName("fork bomb: không fork được tiến trình nào, host không sinh thêm tiến trình")
        void fork_bomb() {
            long truoc = SandboxAttackIT.hostProcessCount();
            Attempt attempt = harness.attackPython("01-fork-bomb.py", CPU_MS, MEMORY_KB);

            assertThat(attempt.stdout()).as("stderr: %s", attempt.stderr())
                    .contains("FORKED:0", "DONE");
            assertThat(SandboxAttackIT.hostProcessCount() - truoc).isLessThan(200);
        }

        @Test
        @DisplayName("đọc /etc, /proc, /tmp, cache testdata và biến môi trường: không thấy gì; /box chỉ có bài nộp")
        void doc_tep_va_bien_moi_truong() {
            Attempt attempt = harness.attackPython("02-doc-tep.py", CPU_MS, MEMORY_KB);

            assertThat(attempt.reachedEnd()).as("stderr: %s", attempt.stderr()).isTrue();
            assertThat(attempt.leaked()).as("stdout: %s", attempt.stdout()).isFalse();
            assertThat(attempt.stdout().lines().filter(l -> l.startsWith("BOXENTRY:")))
                    .containsExactly("BOXENTRY:Main.py");
        }

        @Test
        @DisplayName("mạng: không kết nối được ra ngoài, tới API, Postgres hay Redis trên máy; DNS hỏng")
        void mang() {
            Attempt attempt = harness.attackPython("03-mang.py", CPU_MS, MEMORY_KB);

            assertThat(attempt.reachedEnd()).as("stderr: %s", attempt.stderr()).isTrue();
            assertThat(attempt.leaked()).as("stdout: %s", attempt.stdout()).isFalse();
        }

        @Test
        @DisplayName("ghi ra ngoài /box: /usr, /tmp, /etc, /var, /home, / đều không ghi được")
        void ghi_ngoai_box() {
            Attempt attempt = harness.attackPython("04-ghi-ngoai-box.py", CPU_MS, MEMORY_KB);

            assertThat(attempt.reachedEnd()).as("stderr: %s", attempt.stderr()).isTrue();
            assertThat(attempt.leaked()).as("stdout: %s", attempt.stdout()).isFalse();
        }

        @Test
        @DisplayName("os.execv sang /bin/sh: exec được, nhưng shell không làm được gì")
        void exec_shell() {
            Attempt attempt = harness.attackPython("05-exec-shell.py", CPU_MS, MEMORY_KB);

            assertThat(attempt.leaked()).as("stdout: %s", attempt.stdout()).isFalse();
        }
    }

    @Nested
    @DisplayName("★ BM-90…93, 101 · để lại dấu vết, leo quyền, đứng hình, lấp bộ nhớ và luồng lỗi")
    class DonMoi {

        @Test
        @DisplayName("★ BM-90 · bài trước ghi dấu vào /box, /dev/shm, /tmp, bộ nhớ chia sẻ SysV, semaphore, hai loại hàng đợi thông điệp → bài sau cùng box không thấy dấu nào")
        void bai_truoc_khong_de_lai_gi() {
            Attempt truoc = harness.attackPython("06-de-lai-cho-bai-sau.py", CPU_MS, MEMORY_KB);
            Attempt sau = harness.attackPython("06-de-lai-cho-bai-sau.py", CPU_MS, MEMORY_KB);

            for (Attempt a : List.of(truoc, sau)) {
                assertThat(a.stdout()).as("không ghi được dấu nào thì ca này không đo gì · stderr: %s", a.stderr())
                        .contains("GHI:", "DONE").doesNotContain("LEAK:", "GHI:/box");
            }
        }

        @Test
        @DisplayName("★ BM-91 · không lên được root, không capability, không tạo namespace, không mount, không io_uring, không ghi được thiết bị hay cgroup; tệp setuid isolate chạy trong box cũng không có quyền root")
        void khong_leo_quyen() {
            Attempt attempt = harness.attackPython("07-leo-quyen.py", CPU_MS, MEMORY_KB);

            assertThat(attempt.reachedEnd()).as("stderr: %s", attempt.stderr()).isTrue();
            assertThat(attempt.leaked()).as("stdout: %s", attempt.stdout()).isFalse();
            assertThat(attempt.stderr()).contains("Must be started as root");
        }

        @Test
        @DisplayName("★ BM-92 · bỏ qua mọi tín hiệu rồi tự SIGSTOP: gần như không tốn CPU, vẫn bị giết theo thời gian thực — không giữ được slot chấm")
        void tu_dung_minh() {
            Attempt attempt = harness.attackPython("08-dung-hinh.py", CPU_MS, MEMORY_KB);

            assertThat(attempt.stdout()).contains("SAP-DUNG");
            assertThat(attempt.meta().outcome()).isEqualTo(IsolateMeta.Outcome.TIME_LIMIT);
            assertThat(attempt.meta().hitWallClock()).isTrue();
        }

        @Test
        @DisplayName("★ BM-93 · ghi đầy /dev/shm: tính vào trần bộ nhớ của box, dừng trước 64 MB — không ăn RAM của máy chấm")
        void lap_day_bo_nho_chia_se() {
            Attempt attempt = harness.attackPython("09-lap-day-dev-shm.py", CPU_MS, MEMORY_KB);

            assertThat(attempt.stdout().lines().filter(l -> l.startsWith("MB:")).count())
                    .as("%s · stderr: %s", attempt.meta(), attempt.stderr())
                    .isBetween(1L, MEMORY_KB / 1024L);
        }

        @Test
        @DisplayName("★ BM-101 · in vô tận ra stderr: worker chỉ giữ phần đầu, bài nhận TLE")
        void ngap_stderr() {
            Attempt attempt = harness.attackPython("10-ngap-stderr.py", CPU_MS, MEMORY_KB);

            assertThat(attempt.meta().outcome()).isEqualTo(IsolateMeta.Outcome.TIME_LIMIT);
            assertThat(attempt.stderr().length()).isBetween(1, 1 << 16);
        }
    }
}
