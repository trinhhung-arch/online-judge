package dev.oj.it;

import dev.oj.contests.api.ContestResponses;
import dev.oj.it.MaySaoLuu.KetQua;
import dev.oj.platform.web.CursorPage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

@DisplayName("đổi bản API trên máy thật: scripts/khoi-dong-api.sh doi-jar")
class DoiJarIT {

    // launchd: bật lại API thì ghi "Started" vào log, trừ khi jar đang trỏ tới tên có chữ "hong".
    private static final String LAUNCHCTL_GIA = """
            #!/bin/bash
            echo "$*" >> /tmp/launchctl
            jar=$(readlink ~/oj-release/oj-api-hien-tai.jar)
            case "$*" in
                print*) echo "  pid = 4242" ;;
                *dev.oj.sao-luu*) echo "sao luu khi dang tro $jar" >> /tmp/launchctl
                                  echo moi > ~/oj-backup/ojdb_prod/gio/oj-20991231-2359.dump ;;
                kickstart*) case $jar in *hong*) echo "ERROR $jar" ;; *) echo "Started OjApiApplication" ;; esac \\
                                >> ~/oj-release/api.log ;;
            esac
            """;

    private static final String CURL_GIA = """
            #!/bin/bash
            case "$*" in
                *contests*) cat /tmp/ky-thi.json ;;
                *status*) tail -1 ~/oj-release/api.log | grep -q Started ;;
            esac
            """;

    private static final GenericContainer<?> MAY = new GenericContainer<>("rabbitmq:3.13-management-alpine")
            .withCreateContainerCmdModifier(lenh -> lenh.withEntrypoint("/bin/sleep", "infinity"))
            .withEnv("HOME", "/nha").withEnv("OJ_JAVA", "/bin/true")
            .withCopyFileToContainer(MountableFile.forHostPath("../scripts", 0755), "/repo/scripts")
            .withCopyToContainer(Transferable.of("OJ_X=1\n"), "/repo/.env")
            .withCopyToContainer(Transferable.of(LAUNCHCTL_GIA, 0755), "/usr/local/bin/launchctl")
            .withCopyToContainer(Transferable.of(CURL_GIA, 0755), "/usr/local/bin/curl")
            .withCopyToContainer(Transferable.of("#!/bin/sh\n", 0755), "/usr/local/bin/sleep");

    @BeforeAll
    static void bat() {
        MAY.start();
    }

    @AfterAll
    static void tat() {
        MAY.stop();
    }

    @BeforeEach
    void mayDangChayBanCu() {
        ra("""
                rm -rf ~ /tmp/launchctl && mkdir -p ~/oj-release/nhat-ky ~/oj-backup/ojdb_prod/gio && cd ~/oj-release
                touch -d '2026-01-01 00:00' oj-api-cu.jar oj-api-moi.jar oj-api-hong.jar oj-api-hong-2.jar
                ln -s oj-api-cu.jar oj-api-hien-tai.jar && echo "Started OjApiApplication" > api.log
                touch -d '2026-01-01 00:00' ~/oj-backup/ojdb_prod/gio/oj-20260101-0000.dump
                """);
        kyThi();
    }

    @Test
    @DisplayName("★ DJ-01 · đổi bản: sao lưu khi còn chạy bản cũ, rồi mới trỏ sang bản mới; api.env chỉ chủ máy đọc được")
    void doi_ban() {
        KetQua kq = doiJar("oj-api-moi.jar");

        assertThat(kq.ma()).as(kq.ra()).isZero();
        assertThat(dangTro()).isEqualTo("oj-api-moi.jar");
        assertThat(ra("cat /tmp/launchctl")).containsSubsequence("sao luu khi dang tro oj-api-cu.jar", "kickstart -k");
        assertThat(ra("stat -c %a ~/oj-release/api.env")).isEqualTo("600");
        assertThat(ra("ls ~/oj-release")).as("bản cũ phải còn để lùi về").contains("oj-api-cu.jar");
        assertThat(ra("find ~/oj-release/oj-api-moi.jar -mmin -5"))
                .as("ngày của jar là Last-Modified của trang: giữ ngày cũ thì trình duyệt dùng tiếp JS của bản kia")
                .isNotEmpty();
    }

    @Test
    @DisplayName("★ DJ-02 · bản mới không lên thì tự lùi về bản cũ, API chạy lại, và script vẫn báo hỏng")
    void ban_moi_khong_len() {
        KetQua kq = doiJar("oj-api-hong.jar");

        assertThat(kq.ma()).isNotZero();
        assertThat(kq.ra()).contains("LÙI về oj-api-cu.jar", "đã lùi về oj-api-cu.jar và nó chạy");
        assertThat(dangTro()).isEqualTo("oj-api-cu.jar");
        assertThat(ra("tail -1 ~/oj-release/api.log")).contains("Started");
    }

    @Test
    @DisplayName("★ DJ-03 · cả bản cũ cũng không lên thì nói thẳng là cần người xử lý")
    void ca_hai_khong_len() {
        ra("cd ~/oj-release && ln -sfn oj-api-hong.jar oj-api-hien-tai.jar");
        KetQua kq = doiJar("oj-api-hong-2.jar");

        assertThat(kq.ma()).isNotZero();
        assertThat(kq.ra()).contains("CẢ bản cũ cũng không lên");
    }

    @ParameterizedTest(name = "★ DJ-04 · bắt đầu sau {0} giây, kết thúc sau {1} giây → bị chặn: {2}")
    @CsvSource({"-600, 3600, true", "-3600, 60, true", "1740, 9000, true", "1860, 9000, false", "-3600, -5, false"})
    @DisplayName("đang thi hoặc sắp thi trong 30 phút thì từ chối, chưa đổi gì")
    void ky_thi_chan_deploy(long batDauSau, long ketThucSau, boolean biChan) {
        Instant bayGio = Instant.now();
        kyThi(new ContestResponses.TomTat(1, "da-qua", "Đã qua", "ICPC", bayGio.minusSeconds(9000),
                        bayGio.minusSeconds(5000), true, "DA_KET_THUC"),
                new ContestResponses.TomTat(2, "vong-1", "Vòng 1", "ICPC", bayGio.plusSeconds(batDauSau),
                        bayGio.plusSeconds(ketThucSau), true, "DANG_CHAY"));

        KetQua kq = doiJar("oj-api-moi.jar");

        assertThat(kq.ma() != 0).as(kq.ra()).isEqualTo(biChan);
        assertThat(dangTro()).isEqualTo(biChan ? "oj-api-cu.jar" : "oj-api-moi.jar");
        if (biChan) {
            assertThat(kq.ra()).contains("vong-1").doesNotContain("da-qua");
            assertThat(ra("cat /tmp/launchctl")).doesNotContain("kickstart");
        }
    }

    static Stream<Arguments> cacThieuSot() {
        return Stream.of(
                arguments("DJ-05 · jar nằm ngoài ~/oj-release", "touch /tmp/oj-api-x.jar", "/tmp/oj-api-x.jar",
                        "Jar phải nằm trong"),
                arguments("DJ-06 · jar không có", "true", "/nha/oj-release/oj-api-khong-co.jar", "Không có"),
                arguments("DJ-07 · máy chưa có Java 25", "export OJ_JAVA=/khong/co", "/nha/oj-release/oj-api-moi.jar",
                        "brew install openjdk@25"),
                arguments("DJ-08 · thiếu .env", "mv /repo/.env /repo/.env.cat; trap 'mv /repo/.env.cat /repo/.env' EXIT",
                        "/nha/oj-release/oj-api-moi.jar", "Không có /repo/.env"));
    }

    @ParameterizedTest(name = "★ {0}")
    @MethodSource("cacThieuSot")
    @DisplayName("thiếu điều kiện thì dừng, bản đang chạy không bị đụng tới")
    void thieu_dieu_kien(String ca, String chuanBi, String jar, String loi) {
        KetQua kq = MaySaoLuu.chay(MAY, chuanBi + "; /repo/scripts/khoi-dong-api.sh doi-jar " + jar);

        assertThat(kq.ma()).isNotZero();
        assertThat(kq.ra()).contains(loi);
        assertThat(dangTro()).isEqualTo("oj-api-cu.jar");
        assertThat(ra("cat /tmp/launchctl 2>/dev/null || true")).doesNotContain("kickstart");
    }

    @Test
    @DisplayName("★ DJ-12 · cài lần đầu mà chưa có jar nào: nói rõ là thiếu jar")
    void cai_khi_chua_co_jar() {
        ra("rm ~/oj-release/*.jar");

        KetQua kq = MaySaoLuu.chay(MAY, "/repo/scripts/khoi-dong-api.sh cai");

        assertThat(kq.ma()).isNotZero();
        assertThat(kq.ra()).contains("Chưa có jar nào");
    }

    @Test
    @DisplayName("★ DJ-13 · job sao lưu chạy bản chép trong ~/oj-backup/bin: đổi bản API thì các bản chép ấy mới theo")
    void lam_moi_ban_chep_cua_job_sao_luu() {
        String lenhCai = MaySaoLuu.trich("docs/chi-tiet.md", "(?m)^(cp scripts/\\{.*)$");
        ra("mkdir ~/oj-backup/bin && cd /repo && " + lenhCai + " && for t in ~/oj-backup/bin/*; do echo cu > $t; done");

        KetQua kq = doiJar("oj-api-moi.jar");

        assertThat(kq.ma()).as(kq.ra()).isZero();
        ra("for t in ~/oj-backup/bin/*; do cmp $t /repo/scripts/${t##*/} && [ -x $t ] || exit 1; done");
    }

    /** JSON do đúng lớp trả lời của API sinh ra: đổi tên trường ở API mà quên script thì ca DJ-04 đỏ. */
    private static void kyThi(ContestResponses.TomTat... cac) {
        MAY.copyFileToContainer(Transferable.of(
                new JsonMapper().writeValueAsBytes(new CursorPage<>(List.of(cac), null))), "/tmp/ky-thi.json");
    }

    private static KetQua doiJar(String jar) {
        return MaySaoLuu.chay(MAY, "/repo/scripts/khoi-dong-api.sh doi-jar ~/oj-release/" + jar);
    }

    private static String dangTro() {
        return ra("readlink ~/oj-release/oj-api-hien-tai.jar");
    }

    private static String ra(String lenh) {
        return MaySaoLuu.ra(MAY, lenh);
    }
}
