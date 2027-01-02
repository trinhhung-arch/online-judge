package dev.oj.it;

import dev.oj.it.MaySaoLuu.KetQua;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.MountableFile;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("hai script kiểm sau mỗi lượt deploy: scripts/kiem-sandbox.sh, scripts/kiem-tunnel.sh")
class KiemSauDeployIT {

    private static final String BAO_CAO = "/repo/oj-worker/target/failsafe-reports";
    private static final String MOT_LOP_XANH = "<testsuite name=\"x\" tests=\"14\" errors=\"0\" skipped=\"0\" failures=\"0\">";

    private static final String DOCKER_GIA = """
            #!/bin/sh
            [ "$1" = run ] || exit 0
            [ "$MA" = 0 ] && mkdir -p %1$s && cp /bao-cao/* %1$s
            exit "$MA"
            """.formatted(BAO_CAO);

    private static final GenericContainer<?> MAY = new GenericContainer<>("postgres:16-alpine")
            .withCommand("sleep", "infinity")
            .withCopyFileToContainer(MountableFile.forHostPath("../scripts", 0755), "/repo/scripts")
            .withCopyToContainer(Transferable.of(MOT_LOP_XANH), "/bao-cao/TEST-x.SandboxAttackIT.xml")
            .withCopyToContainer(Transferable.of(MOT_LOP_XANH), "/bao-cao/TEST-x.SandboxAttackBoSungIT.xml")
            .withCopyToContainer(Transferable.of(DOCKER_GIA, 0755), "/usr/local/bin/docker")
            .withCopyToContainer(Transferable.of("#!/bin/sh\necho \"$MA\"\n", 0755), "/usr/local/bin/curl")
            // mktemp của macOS nhận "-t <tiền tố>", của Linux thì đòi thêm XXXXXX.
            .withCopyToContainer(Transferable.of("#!/bin/sh\nexec /bin/mktemp\n", 0755), "/usr/local/bin/mktemp");

    @BeforeAll
    static void bat() {
        MAY.start();
    }

    @AfterAll
    static void tat() {
        MAY.stop();
    }

    @ParameterizedTest(name = "★ VH-01 · docker run thoát {0}")
    @CsvSource({"125, 1, Failsafe chưa chạy được ca nào", "1, 1, Failsafe chưa chạy được ca nào", "0, 0, 28 ca xanh"})
    @DisplayName("báo cáo xanh của lần trước còn đó: chỉ ca chạy trong lượt này mới được tính")
    void khong_tinh_bao_cao_cu(int maDocker, int maScript, String ketLuan) {
        MaySaoLuu.ra(MAY, "mkdir -p " + BAO_CAO + " && cp /bao-cao/* " + BAO_CAO);

        KetQua kq = MaySaoLuu.chay(MAY, "MA=" + maDocker + " /repo/scripts/kiem-sandbox.sh --khong-build");

        assertThat(kq.ma()).as(kq.ra()).isEqualTo(maScript);
        assertThat(kq.ra()).contains(ketLuan);
    }

    @ParameterizedTest(name = "★ VH-02 · trang trả {0}")
    @CsvSource({"530, cloudflared chưa chạy", "502, Tunnel lên nhưng oj-api không trả lời", "000, DNS chưa trỏ"})
    @DisplayName("trang không lên: chỉ đúng chỗ hỏng")
    void trang_khong_len(String ma, String lyDo) {
        KetQua kq = MaySaoLuu.chay(MAY, "MA=" + ma + " /repo/scripts/kiem-tunnel.sh oj.vi-du.com");

        assertThat(kq.ma()).as(kq.ra()).isEqualTo(1);
        assertThat(kq.ra()).contains(lyDo);
    }
}
