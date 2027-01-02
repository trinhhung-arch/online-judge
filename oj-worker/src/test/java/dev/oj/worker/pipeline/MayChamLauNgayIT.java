package dev.oj.worker.pipeline;

import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.worker.ApiGia;
import dev.oj.worker.WorkerFixtures;
import dev.oj.worker.client.JudgeDoorbell;
import dev.oj.worker.client.ResultBuffer;
import dev.oj.worker.config.GracefulShutdown;
import dev.oj.worker.config.WorkerProperties;
import dev.oj.worker.sandbox.IsolateBox;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Máy chấm chạy lâu ngày")
class MayChamLauNgayIT {

    private static final int SLOT = 6;
    private static final int BOX = 950;
    private static final Path ISOLATE = Path.of("/usr/local/bin/isolate");
    private static final DataSize CACHE_CHAT = DataSize.ofMegabytes(6);

    /** Số bài của ca chấm liên tục; chạy tay thì đặt {@code -Doj.test.so-bai=20000}. */
    private static final int SO_BAI = Integer.getInteger("oj.test.so-bai", 160);

    private record Bai(String tep, String ma, int gioiHanMs, Verdict verdict, Integer testSai, int testDaChay) {
    }

    private static final List<Bai> DU_LOAI = List.of(
            new Bai("Main.cpp", "#include <cstdio>\nint main(){int a,b;scanf(\"%d%d\",&a,&b);printf(\"%d\",a+b);}",
                    1_000, Verdict.AC, null, 2),
            new Bai("Main.py", "a, b = map(int, input().split())\nprint(a + b)", 1_000, Verdict.AC, null, 2),
            new Bai("Main.cpp", "#include <cstdio>\nint main(){puts(\"7\");}", 1_000, Verdict.WA, 2, 2),
            new Bai("Main.cpp", "#include <cstdio>\nint main(){int a,b;scanf(\"%d%d\",&a,&b);printf(\"%d\",a+b);return a>3;}",
                    1_000, Verdict.RE, 2, 2),
            new Bai("Main.cpp", "int main(){volatile long x=0;for(;;)++x;}", 200, Verdict.TLE, 1, 1),
            new Bai("Main.py", "import time\ntime.sleep(9)", 200, Verdict.TLE, 1, 1),
            new Bai("Main.py", "a = [1] * 50_000_000", 1_000, Verdict.MLE, 1, 1),
            new Bai("Main.cpp", "int main(){ thieu_ngoac(; }", 1_000, Verdict.CE, null, 0));

    @TempDir
    Path work;

    private final ApiGia api = new ApiGia();

    @BeforeEach
    void canIsolate() {
        WorkerFixtures.requireIsolate(ISOLATE);
    }

    @ParameterizedTest(name = "[{index}] bài {0}, {1} slot")
    @CsvSource({".cpp, 1", ".py, 6"})
    @DisplayName("★ CV-01 · mỗi bài chấm 20 lần, xen kẽ với các bài khác: lần nào cũng cùng verdict, cùng điểm, cùng test sai")
    void cham_20_lan_nhu_nhau(String duoi, int slot) throws Exception {
        List<Bai> cac = DU_LOAI.stream().filter(b -> b.tep().endsWith(duoi)).toList();

        chamHet(cauHinh(slot, Duration.ofSeconds(5)), cac, 20 * cac.size());

        for (JudgeResultDto kq : api.daNhan) {
            Bai b = cac.get((int) (kq.submissionId() % cac.size()));
            assertThat(new Bai(b.tep(), b.ma(), b.gioiHanMs(), kq.verdict(), kq.failedTestOrdinal(), kq.testsRun()))
                    .as("submission %d: %s", kq.submissionId(), kq.isolateStatus()).isEqualTo(b);
            assertThat(kq.score()).isEqualTo(kq.verdict() == Verdict.AC ? 100 : 0);
        }
    }

    @Test
    @DisplayName("★ LN-01 · sáu slot chấm liên tục với cache chật: không để lại luồng, tệp mở, tiến trình, box, cgroup hay mảnh tệp nào")
    void cham_lien_tuc_khong_ro_ri() throws Exception {
        WorkerProperties cauHinh = cauHinh(SLOT, Duration.ofSeconds(5));
        chamHet(cauHinh, DU_LOAI, 2 * DU_LOAI.size());
        Vet truoc = Vet.lay();
        api.daNhan.clear();

        chamHet(cauHinh, DU_LOAI, SO_BAI);

        assertThat(api.daNhan).extracting(JudgeResultDto::submissionId).doesNotHaveDuplicates();
        Vet sau = Vet.lay();
        assertThat(sau.luong()).as("luồng").isEqualTo(truoc.luong());
        assertThat(sau.tepMo()).as("tệp đang mở").isLessThanOrEqualTo(truoc.tepMo() + 3);
        assertThat(sau.tienTrinhCon()).as("tiến trình con").isZero();

        List<Path> cache = tepTrong(work);
        assertThat(cache).noneMatch(tep -> tep.toString().endsWith(".part"));
        assertThat(cache.stream().filter(tep -> tep.startsWith(work.resolve("binaries"))).mapToLong(tep -> tep.toFile().length()).sum())
                .isBetween(1L, CACHE_CHAT.toBytes());
        assertThat(cache.stream().filter(tep -> tep.startsWith(work.resolve("meta"))).count()).isLessThanOrEqualTo(SLOT);
    }

    @Test
    @DisplayName("★ TW-03 · worker lần trước bị giết giữa lúc chấm, để lại box còn tệp: worker mới dùng lại đúng box ấy, bài mới không thấy tệp cũ")
    void box_bo_do_cua_lan_truoc() throws Exception {
        WorkerProperties cauHinh = cauHinh(SLOT, Duration.ofSeconds(5));
        for (int box = BOX; box < BOX + SLOT; box++) {
            IsolateBox.open(cauHinh.sandbox(), box, work.resolve("meta")).write("cu.txt", "dau vet");
        }
        assertThat(boxConLai()).hasSize(2 * SLOT);
        String ma = "import os\na, b = map(int, input().split())\nprint(0 if os.path.exists('cu.txt') else a + b)";
        IntStream.range(0, SLOT).forEach(i -> api.hangDoi.add(WorkerFixtures.bai(i + 1, "Main.py", ma, 1_000)));

        chay(cauHinh, () -> cho(() -> api.daNhan.size() == SLOT));

        assertThat(api.daNhan).extracting(JudgeResultDto::verdict).containsOnly(Verdict.AC);
        assertThat(boxConLai()).isEmpty();
    }

    @Test
    @DisplayName("★ TW-01 · tắt worker khi bài sắp chấm xong: chấm nốt, gửi kết quả, dọn box rồi mới dừng")
    void tat_khi_bai_sap_xong() throws Exception {
        String ma = "import time\ntime.sleep(0.4)\na, b = map(int, input().split())\nprint(a + b)";
        api.hangDoi.add(WorkerFixtures.bai(1, "Main.py", ma, 2_000));

        Duration mat = chay(cauHinh(SLOT, Duration.ofSeconds(10)), () -> cho(MayChamLauNgayIT::dangChayBai));

        assertThat(api.daNhan).extracting(JudgeResultDto::verdict).containsExactly(Verdict.AC);
        assertThat(mat).as("xong bài là dừng, không ngồi hết thời gian chờ").isLessThan(Duration.ofSeconds(8));
        assertThat(boxConLai()).isEmpty();
    }

    @Test
    @DisplayName("★ TW-02 · tắt worker khi bài còn lâu mới xong: hết thời gian chờ thì cắt, không gửi verdict nào, không để chương trình của thí sinh chạy tiếp")
    void tat_khi_bai_con_lau() throws Exception {
        api.hangDoi.add(WorkerFixtures.bai(1, "Main.cpp", "int main(){volatile long x=0;for(;;)++x;}", 20_000));

        Duration mat = chay(cauHinh(SLOT, Duration.ofMillis(500)), () -> cho(MayChamLauNgayIT::dangChayBai));

        assertThat(mat).isLessThan(Duration.ofSeconds(8));
        assertThat(api.daNhan).isEmpty();
        assertThat(api.soLanIe).as("IE gửi về API").hasValue(0);
        assertThat(boxConLai()).isEmpty();
        cho(() -> ProcessHandle.current().descendants().findAny().isEmpty());
        assertThat(dangChayBai()).isFalse();
    }

    private WorkerProperties cauHinh(int slot, Duration anHan) {
        return WorkerFixtures.properties(WorkerFixtures.sandbox(work, BOX, ISOLATE, CACHE_CHAT, 0), slot, anHan);
    }

    /** Chấm {@code soBai} bài, xoay vòng qua {@code cac}: mã submission chia lấy dư ra bài nào. */
    private void chamHet(WorkerProperties cauHinh, List<Bai> cac, int soBai) {
        for (int i = 0; i < soBai; i++) {
            Bai b = cac.get(i % cac.size());
            api.hangDoi.add(WorkerFixtures.bai(cac.size() + i, b.tep(), b.ma(), b.gioiHanMs()));
        }
        chay(cauHinh, () -> {
            cho(() -> api.daNhan.size() == soBai);
            assertThat(boxConLai()).as("box và cgroup sau bài cuối, trước khi tắt worker").isEmpty();
            assertThat(api.soLanIe).as("IE gửi về API").hasValue(0);
        });
    }

    /** Bật worker, làm {@code viec}, rồi tắt đúng thứ tự như Spring tắt. Trả về thời gian tắt. */
    private Duration chay(WorkerProperties cauHinh, Runnable viec) {
        try (var buffer = new ResultBuffer(api, cauHinh)) {
            var loop = new JudgeLoop(api, WorkerFixtures.mayCham(cauHinh, api), buffer, new JudgeDoorbell(), cauHinh);
            loop.start();
            long batDauTat;
            try {
                viec.run();
            } finally {
                batDauTat = System.nanoTime();
                loop.stop();
                new GracefulShutdown(buffer, cauHinh).stop();
            }
            return Duration.ofNanos(System.nanoTime() - batDauTat);
        }
    }

    private static boolean dangChayBai() {
        try (Stream<Path> tienTrinh = Files.list(Path.of("/proc"))) {
            return tienTrinh.filter(p -> Character.isDigit(p.getFileName().toString().charAt(0))).anyMatch(p -> {
                try {
                    String lenh = Files.readString(p.resolve("cmdline"));
                    // Khớp cả /box/: máy ảo của GitHub có sẵn dịch vụ hệ thống chạy bằng /usr/bin/python3.
                    return lenh.startsWith("/box/prog") || lenh.startsWith("/usr/bin/python3\0/box/");
                } catch (IOException vuaThoat) {
                    return false;
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Path> boxConLai() {
        try {
            Path cgroup = Path.of(Files.readString(Path.of("/run/isolate/cgroup")).strip());
            return IntStream.range(BOX, BOX + SLOT).boxed()
                    .flatMap(box -> Stream.of(Path.of("/var/local/lib/isolate/" + box), cgroup.resolve("box-" + box)))
                    .filter(Files::exists).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Path> tepTrong(Path goc) throws IOException {
        try (Stream<Path> tep = Files.walk(goc)) {
            return tep.filter(Files::isRegularFile).toList();
        }
    }

    private static void cho(BooleanSupplier xong) {
        long han = System.nanoTime() + Duration.ofSeconds(30 + SO_BAI / 5).toNanos();
        while (!xong.getAsBoolean()) {
            assertThat(System.nanoTime()).as("chờ quá lâu").isLessThan(han);
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private record Vet(List<String> luong, long tepMo, long tienTrinhCon) {

        static Vet lay() throws IOException {
            try (Stream<Path> tep = Files.list(Path.of("/proc/self/fd"))) {
                return new Vet(Thread.getAllStackTraces().keySet().stream().map(Thread::getName)
                        .filter(ten -> !ten.startsWith("process reaper")).sorted().collect(Collectors.toList()),
                        tep.count(), ProcessHandle.current().descendants().count());
            }
        }
    }
}
