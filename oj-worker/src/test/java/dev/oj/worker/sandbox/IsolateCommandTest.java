package dev.oj.worker.sandbox;

import dev.oj.worker.WorkerFixtures;
import dev.oj.worker.config.WorkerProperties.Sandbox;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IsolateCommandTest {

    private static final Sandbox CFG = WorkerFixtures.sandbox(Path.of("/tmp/oj-test"));
    private static final Path META = Path.of("/tmp/oj-test/box.meta");

    @Test
    @DisplayName("không bao giờ có --share-net · --special-files · --inherit-fds · --full-env")
    void khongCoCoCam() {
        List<String> run = IsolateCommand.run(CFG, 0, META, 1000, 2000, 65536, List.of("/box/p"));
        List<String> compile = IsolateCommand.compile(CFG, 0, META, 10000, 524288,
                List.of("/usr/bin/g++", "-o", "prog", "Main.cpp"));

        assertThat(run).doesNotContain("--share-net", "--special-files", "--inherit-fds",
                "--full-env", "-e");
        assertThat(compile).doesNotContain("--share-net", "--special-files", "--inherit-fds",
                "--full-env", "-e");
    }

    @Test
    @DisplayName("assertNoForbiddenFlags chặn cả dòng lệnh do người sau này thêm")
    void chanCoCamOMoiDongLenh() {
        assertThatThrownBy(() -> IsolateCommand.assertNoForbiddenFlags(
                List.of("isolate", "--cg", "--share-net", "--run")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("--share-net");
    }

    @Test
    @DisplayName("★ BM-82 · mọi cờ worker đưa cho isolate nằm trong danh sách đã duyệt — thêm cờ mới, kể cả viết tắt (--share, -se), là đỏ ở đây trước")
    void chi_dung_co_da_duyet() {
        java.util.Set<String> daDuyet = java.util.Set.of("--cg", "-b", "--init", "--cleanup", "-M", "-s", "-t", "-w",
                "--cg-mem", "--processes", "-n", "-f", "-x", "-E", "--dir", "-c", "--run", "--");
        for (List<String> lenh : List.of(IsolateCommand.init(CFG, 0), IsolateCommand.cleanup(CFG, 0),
                IsolateCommand.run(CFG, 0, META, 1000, 2000, 65536, List.of("/box/prog")),
                IsolateCommand.compile(CFG, 0, META, 10000, 524288, List.of("/usr/bin/g++")))) {
            int het = lenh.contains("--") ? lenh.indexOf("--") + 1 : lenh.size();
            assertThat(lenh.subList(1, het)).filteredOn(c -> c.startsWith("-"))
                    .allSatisfy(c -> assertThat(daDuyet).contains(c.split("=")[0]));
        }
    }

    @Test
    @DisplayName("★ BM-82 · chương trình của người dùng chỉ nhận PATH; bước biên dịch chỉ thêm HOME và LANG — không biến môi trường nào của worker (secret, mật khẩu RabbitMQ) đi vào box")
    void bien_moi_truong_trong_box() {
        assertThat(giaTriCua("-E", IsolateCommand.run(CFG, 0, META, 1000, 2000, 65536, List.of("/box/p"))))
                .containsExactly("PATH=/usr/bin:/bin");
        assertThat(giaTriCua("-E", IsolateCommand.compile(CFG, 0, META, 10000, 524288, List.of("/usr/bin/g++"))))
                .containsExactly("PATH=/usr/bin:/bin", "HOME=/box", "LANG=C.UTF-8");
    }

    @Test
    @DisplayName("★ BM-82 · luật --dir chỉ gỡ /proc và /tmp, đổi /box thành chỉ đọc lúc chạy (và gắn PCH chỉ đọc lúc biên dịch); không luật nào mở quyền ghi, chạy hay thiết bị")
    void luat_dir_khong_mo_them_gi() {
        assertThat(IsolateCommand.run(CFG, 0, META, 1000, 2000, 65536, List.of("/box/p")))
                .filteredOn(c -> c.startsWith("--dir")).containsExactly("--dir=/box=./box", "--dir=/proc=", "--dir=/tmp=");
        assertThat(IsolateCommand.compile(CFG, 0, META, 10000, 524288, List.of("/usr/bin/g++")))
                .filteredOn(c -> c.startsWith("--dir")).hasSize(3)
                .allMatch(c -> c.endsWith("=") || c.endsWith(":maybe"))
                .noneMatch(c -> c.matches(".*:(rw|dev|noexec|fs|tmp|norec).*"));
    }

    @Test
    @DisplayName("★ BM-82 · đối số trong mẫu lệnh chạy đứng SAU dấu -- nên không bao giờ thành cờ của isolate")
    void doi_so_chuong_trinh_khong_thanh_co() {
        List<String> chuongTrinh = List.of("/box/p", "--processes=9999", "--dir=/etc:rw", "-E", "X=1", "--cg-mem", "99999999");
        List<String> lenh = IsolateCommand.run(CFG, 0, META, 1000, 2000, 65536, chuongTrinh);

        assertThat(lenh.subList(lenh.indexOf("--") + 1, lenh.size())).isEqualTo(chuongTrinh);
        assertThat(lenh.subList(0, lenh.indexOf("--"))).endsWith("--run")
                .doesNotContain("--processes=9999", "--dir=/etc:rw", "X=1", "99999999");
    }

    private static List<String> giaTriCua(String co, List<String> lenh) {
        return java.util.stream.IntStream.range(1, lenh.size()).filter(i -> lenh.get(i - 1).equals(co))
                .mapToObj(lenh::get).toList();
    }

    @Test
    @DisplayName("luôn có --cg: giới hạn do kernel ép, không do worker đếm")
    void luonBatCgroup() {
        assertThat(IsolateCommand.run(CFG, 3, META, 1000, 2000, 65536, List.of("/box/p")))
                .contains("--cg")
                .containsSequence("-b", "3")
                .containsSequence("-M", META.toString())
                .contains("--cg-mem", "65536");
    }

    @Test
    @DisplayName("bước chạy gỡ /proc và /tmp — hai đường rò rỉ mặc định của isolate")
    void goProcVaTmpOBuocChay() {
        assertThat(IsolateCommand.run(CFG, 0, META, 1000, 2000, 65536, List.of("/box/p")))
                .contains("--dir=/proc=", "--dir=/tmp=");
    }

    @Test
    @DisplayName("giới hạn thời gian dùng dấu chấm kể cả khi máy đặt locale vi-VN")
    void thoiGianKhongPhuThuocLocale() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("vi-VN"));
            assertThat(IsolateCommand.run(CFG, 0, META, 1500, 3000, 65536, List.of("/box/p")))
                    .contains("1.500", "3.000");
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    @DisplayName("bước biên dịch cho nhiều tiến trình hơn bước chạy — g++ fork ra cc1plus")
    void bienDichDuocForkNhieuHon() {
        assertThat(IsolateCommand.compile(CFG, 0, META, 10000, 524288, List.of("/usr/bin/g++")))
                .contains("--processes=" + CFG.compile().processes());
        assertThat(IsolateCommand.run(CFG, 0, META, 1000, 2000, 65536, List.of("/box/p")))
                .contains("--processes=" + CFG.run().processes());
    }

    @Test
    @DisplayName("★ PCH chỉ gắn vào box lúc biên dịch, không lúc chạy")
    void pch_chi_o_buoc_bien_dich() {
        String mount = "--dir=" + IsolateCommand.PCH_DIR + "=" + CFG.compile().pchDir() + ":maybe";

        assertThat(IsolateCommand.compile(CFG, 0, META, 10_000, 262_144, List.of("/usr/bin/g++")))
                .contains(mount);
        assertThat(IsolateCommand.run(CFG, 0, META, 1000, 2000, 262_144, List.of("/box/prog")))
                .as("bước chạy không có lý do nào để thấy PCH")
                .doesNotContain(mount);
    }

    @Test
    @DisplayName("host chưa dựng PCH thì dùng cờ :maybe, không phải một lỗi khởi động")
    void thieu_pch_thi_hong_nhe() {
        assertThat(IsolateCommand.compile(CFG, 0, META, 10_000, 262_144, List.of("/usr/bin/g++")))
                .anyMatch(arg -> arg.startsWith("--dir=" + IsolateCommand.PCH_DIR + "=")
                        && arg.endsWith(":maybe"));
    }
}
