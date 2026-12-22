package dev.oj.worker.sandbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TienTrinhCoHanTest {

    private static final long CON_NGU_MS = 12_000;

    @TempDir
    Path thuMuc;

    @Test
    @DisplayName("★ tiến trình treo mà vẫn giữ stdout → hết hạn là bị giết và báo lỗi sandbox, không chờ nó đóng stdout")
    void treo_van_giu_stdout() {
        long batDau = System.nanoTime();

        assertThatThrownBy(() -> chay(Duration.ofSeconds(1), Duration.ofSeconds(5), "ngu"))
                .isInstanceOf(SandboxException.class)
                .hasMessageContaining("không thoát sau PT1S");

        assertThat(Duration.ofNanos(System.nanoTime() - batDau)).isLessThan(Duration.ofMillis(CON_NGU_MS));
        assertThat(conSong()).as("tiến trình bỏ lại sẽ giữ hộp cho tới khi có người xoá tay").isEmpty();
    }

    @Test
    @DisplayName("★ tiến trình đã thoát nhưng cháu của nó còn giữ stdout → lỗi sandbox, không chờ mãi và không đoán verdict")
    void chau_giu_stdout() {
        assertThatThrownBy(() -> chay(Duration.ofSeconds(10), Duration.ofSeconds(1), "de-lai-chau"))
                .isInstanceOf(SandboxException.class)
                .hasMessageContaining("output chưa đóng");
    }

    @Test
    @DisplayName("★ luồng chấm bị ngắt lúc tắt máy → giết tiến trình, giữ cờ ngắt")
    void bi_ngat() throws Exception {
        List<Object> ketQua = new ArrayList<>();
        Thread luong = new Thread(() -> {
            try {
                chay(Duration.ofSeconds(10), Duration.ofSeconds(5), "ngu");
            } catch (Exception e) {
                ketQua.add(e);
                ketQua.add(Thread.currentThread().isInterrupted());
            }
        });
        luong.start();
        while (conSong().isEmpty()) {
            Thread.sleep(20);
        }
        luong.interrupt();
        luong.join(CON_NGU_MS);

        assertThat(ketQua).hasSize(2);
        assertThat(ketQua.get(0)).isInstanceOf(SandboxException.class);
        assertThat(ketQua.get(1)).isEqualTo(true);
        assertThat(conSong()).isEmpty();
    }

    @Test
    @DisplayName("chạy bình thường: đủ mã thoát, stdout cắt đúng trần, stderr đọc riêng")
    void chay_binh_thuong() throws IOException {
        var kq = chay(Duration.ofSeconds(10), Duration.ofSeconds(5), "in");

        assertThat(kq.maThoat()).isEqualTo(7);
        assertThat(kq.stdout().bytes()).hasSize(1_000);
        assertThat(kq.stdout().totalBytes()).isEqualTo(200_000);
        assertThat(kq.stdout().truncated()).isTrue();
        assertThat(kq.stderr().text()).isEqualTo("loi");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("★ gửi SIGTERM trước SIGKILL — isolate chỉ kịp giết bài trong hộp khi nhận SIGTERM")
    void xin_thoat_truoc_khi_giet() {
        Path dau = thuMuc.resolve("da-don");

        assertThatThrownBy(() -> chay(Duration.ofSeconds(3), Duration.ofSeconds(5), "ngu", dau.toString()))
                .isInstanceOf(SandboxException.class);

        assertThat(dau).exists();
    }

    private static TienTrinhCoHan.KetQua chay(Duration han, Duration hanDon, String... thamSo)
            throws IOException {
        return TienTrinhCoHan.chay(new ProcessBuilder(lenhCon(thamSo)), "tien-trinh-thu", 1_000, 1_000,
                han, hanDon);
    }

    private static List<String> lenhCon(String... thamSo) {
        List<String> lenh = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), Con.class.getName()));
        lenh.addAll(List.of(thamSo));
        return lenh;
    }

    private static List<ProcessHandle> conSong() {
        return ProcessHandle.current().children().filter(ProcessHandle::isAlive).toList();
    }

    static class Con {

        public static void main(String[] args) throws Exception {
            switch (args[0]) {
                case "in" -> {
                    System.out.write("a".repeat(200_000).getBytes());
                    System.out.flush();
                    System.err.print("loi");
                    System.exit(7);
                }
                case "de-lai-chau" -> new ProcessBuilder(lenhCon("ngu")).inheritIO().start();
                default -> {
                    if (args.length > 1) {
                        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                            try {
                                Files.createFile(Path.of(args[1]));
                            } catch (IOException e) {
                                throw new java.io.UncheckedIOException(e);
                            }
                        }));
                    }
                    Thread.sleep(CON_NGU_MS);
                }
            }
        }
    }
}
