package dev.oj.it;

import dev.oj.contract.Sha256;
import dev.oj.it.MaySaoLuu.KetQua;
import dev.oj.problems.domain.ProblemsException;
import dev.oj.problems.infrastructure.MinioTestdataStore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.images.builder.Transferable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/** MinIO thật, script thật. Cùng nhãn với MinioTestdataStoreIT nên CI bỏ qua: chạy tay trên máy kéo được ảnh. */
@Tag("minio-that")
@DisplayName("testdata mỗi đêm: scripts/sao-luu-testdata.sh")
class SaoLuuTestdataIT {

    private static final String NGUOI = "quan-tri";
    private static final String KHOA = UUID.randomUUID().toString();
    private static final AtomicInteger SO = new AtomicInteger();

    // Script nói chuyện với MinIO qua 127.0.0.1 và lệnh mc, nên cả hai phải ở cùng container với script.
    private static final GenericContainer<?> MAY = MaySaoLuu.trangBi(new GenericContainer<>(new ImageFromDockerfile()
                    .withFileFromString("Dockerfile", """
                            FROM postgres:16-alpine
                            COPY --from=%s /usr/bin/mc /usr/bin/silo /usr/local/bin/
                            """.formatted(MaySaoLuu.trich("docker-compose.yml", "image: (\\S*/silo:\\S+)")))))
            .withCopyToContainer(
                    Transferable.of("#!/bin/sh\nshift 2; exec sha256sum \"$@\"\n", 0755), "/usr/local/bin/shasum")
            .withEnv("MINIO_ROOT_USER", NGUOI).withEnv("MINIO_ROOT_PASSWORD", KHOA)
            .withExposedPorts(9000).withCommand("silo", "server", "/data")
            .waitingFor(Wait.forHttp("/minio/health/ready").forPort(9000));

    private final String kho = "/sao-luu/" + SO.incrementAndGet();
    private MinioTestdataStore minio;

    @BeforeAll
    static void bat() {
        MAY.start();
        ra("mc alias set oj http://127.0.0.1:9000 " + NGUOI + " " + KHOA);
    }

    @AfterAll
    static void tat() {
        MAY.stop();
    }

    @BeforeEach
    void minioTrong() {
        ra("mc rb --force oj/oj-testdata || true");
        minio = new MinioTestdataStore("http://" + MAY.getHost() + ":" + MAY.getMappedPort(9000), NGUOI, KHOA);
    }

    @Test
    @DisplayName("★ KT-01 · chép đủ mọi tệp, đêm sau chép thêm tệp mới; --kiem đỏ trước lần đầu và xanh sau đó")
    void chep_du() {
        assertThat(chay("--kiem").ma()).as("chưa từng sao lưu").isNotZero();
        String mot = nap("một");
        saoLuuDat();
        String hai = nap("hai");
        String ba = nap("ba ".repeat(500_000));

        saoLuuDat();

        assertThat(ra("cd " + kho + "/kho && find . -type f | sed 's|.*/||'").lines())
                .containsExactlyInAnyOrder(mot, hai, ba);
        assertThat(ra("stat -c %a " + kho)).isEqualTo("700");
        assertThat(chay("--kiem").ma()).isZero();
    }

    @Test
    @DisplayName("★ KT-02 · MinIO mất một tệp: báo hỏng, nêu cách đưa lại, và bản sao KHÔNG bị xoá theo")
    void minio_mat_tep() {
        nap("còn");
        String mat = nap("sẽ mất");
        saoLuuDat();
        ra("mc rm --recursive --force oj/oj-testdata/testdata/" + mat.substring(0, 2));
        ra("echo 1000 > " + kho + "/moc-thanh-cong");

        KetQua kq = chay("");

        assertThat(kq.ma()).isNotZero();
        assertThat(kq.ra()).contains("MinIO mất 1 tệp", mat, "--khoi-phuc");
        assertThat(ra("cat " + kho + "/moc-thanh-cong")).as("mốc không được nhích khi hỏng").isEqualTo("1000");

        assertThat(chay("--khoi-phuc").ma()).isZero();
        assertThat(doc(mat)).isEqualTo("sẽ mất");
        saoLuuDat();
    }

    @Test
    @DisplayName("★ KT-03 · bản sao hỏng ngầm, cùng kích thước: bị phát hiện; xoá nó rồi chạy lại như câu báo thì lành")
    void ban_sao_hong_ngam() {
        String ma = nap("nội dung đúng");
        saoLuuDat();
        lamHong(kho + "/kho/testdata/" + ma.substring(0, 2) + "/" + ma);

        KetQua kq = chay("");
        assertThat(kq.ma()).isNotZero();
        assertThat(kq.ra()).contains("Bản sao KHÔNG đủ", ma);

        ra("find " + kho + "/kho -name " + ma + " -delete");
        saoLuuDat();
        assertThat(ra("cat $(find " + kho + "/kho -name " + ma + ")")).isEqualTo("nội dung đúng");
    }

    @Test
    @DisplayName("★ KT-04 · tệp trên MinIO không khớp mã băm của nó: báo hỏng, không tính là đã có bản sao")
    void tep_nguon_hong() {
        String ma = Sha256.hexOf("bản đúng");
        byte[] sai = "bản sai".getBytes(StandardCharsets.UTF_8);
        minio.luu(ma, new ByteArrayInputStream(sai), sai.length);

        KetQua kq = chay("");

        assertThat(kq.ma()).isNotZero();
        assertThat(kq.ra()).contains("Bản sao KHÔNG đủ", ma);
    }

    @Test
    @DisplayName("★ KT-05 · kho rỗng, hoặc bucket chưa có, là báo hỏng chứ không phải \"đã sao lưu 0 tệp\"")
    void kho_rong() {
        assertThat(chay("").ma()).as("chưa có bucket").isNotZero();
        ra("mc mb oj/oj-testdata");
        KetQua kq = chay("");
        assertThat(kq.ma()).as("bucket rỗng").isNotZero();
        assertThat(kq.ra()).contains("kho oj-testdata rỗng");
    }

    @Test
    @DisplayName("★ KT-06 · mất trắng MinIO: khôi phục xong thì API đọc lại được đúng từng byte")
    void khoi_phuc_len_minio_trong() {
        String mot = nap("5\n1 2 3 4 5\n");
        String hai = nap("khối lớn ".repeat(300_000));
        saoLuuDat();
        minioTrong();

        KetQua kq = chay("--khoi-phuc");

        assertThat(kq.ma()).as(kq.ra()).isZero();
        assertThat(kq.ra()).contains("Đã khôi phục 2 tệp");
        assertThat(doc(mot)).isEqualTo("5\n1 2 3 4 5\n");
        assertThat(doc(hai)).isEqualTo("khối lớn ".repeat(300_000));
    }

    @Test
    @DisplayName("★ KT-07 · bản sao có tệp hỏng thì không khôi phục gì hết, nêu tên tệp hỏng")
    void khoi_phuc_tu_ban_sao_hong() {
        nap("lành");
        String hong = nap("sẽ hỏng");
        saoLuuDat();
        lamHong(kho + "/kho/testdata/" + hong.substring(0, 2) + "/" + hong);
        minioTrong();

        KetQua kq = chay("--khoi-phuc");

        assertThat(kq.ma()).isNotZero();
        assertThat(kq.ra()).contains("Chưa ghi gì lên MinIO", hong);
        assertThat(ra("mc ls oj")).as("MinIO phải còn trống").isEmpty();
    }

    @Test
    @DisplayName("★ KT-08 · đĩa của MinIO hỏng một byte làm tệp không đọc được: khôi phục xong thì đọc lại đúng")
    void khoi_phuc_tep_hong_tren_dia() {
        String lon = "khối lớn ".repeat(100_000);
        String ma = nap(lon);
        ra("sleep 1.1");
        saoLuuDat();
        ra("printf X | dd of=$(find /data/oj-testdata -name part.1) bs=1 seek=700000 conv=notrunc 2> /dev/null");
        assertThatThrownBy(() -> doc(ma)).as("điều kiện của ca này: tệp đang không đọc được")
                .isInstanceOf(ProblemsException.class);

        KetQua kq = chay("--khoi-phuc");

        assertThat(kq.ma()).as(kq.ra()).isZero();
        assertThat(doc(ma)).isEqualTo(lon);
    }

    @Test
    @DisplayName("★ KT-09 · ổ đĩa chạm ngưỡng thì không chép thêm; còn dưới ngưỡng một phần trăm thì vẫn chép")
    void nguong_dia() {
        nap("một");
        int dung = Integer.parseInt(ra("mkdir -p " + kho + " && df -P " + kho + " | awk 'NR==2 {print $5}' | tr -d %"));

        KetQua kq = MaySaoLuu.chay(MAY, lenh("OJ_TESTDATA_BACKUP_MAX_DISK=" + dung, ""));
        assertThat(kq.ma()).isNotZero();
        assertThat(kq.ra()).contains("Ổ chứa bản sao đã dùng " + dung + "%");
        assertThat(MaySaoLuu.chay(MAY, lenh("OJ_TESTDATA_BACKUP_MAX_DISK=" + (dung + 1), "")).ma()).isZero();
    }

    static Stream<Arguments> cacKieuHong() {
        return Stream.of(
                arguments("KT-10 · container MinIO không chạy", "DOCKER_CHAY=false", "", "không chạy"),
                arguments("KT-11 · gõ sai tên tham số", "", "--khoiphuc", "Tham số lạ"),
                arguments("KT-12 · MinIO từ chối đăng nhập", "MINIO_ROOT_USER=nguoi-la", "", "Chép từ MinIO hỏng"),
                arguments("KT-13 · khôi phục khi chưa có bản sao nào", "OJ_TESTDATA_BACKUP_DIR=/trong", "--khoi-phuc",
                        "Không có bản sao nào"));
    }

    @ParameterizedTest(name = "★ {0}")
    @MethodSource("cacKieuHong")
    @DisplayName("hỏng thì báo hỏng, mốc thành công đứng yên")
    void hong_thi_bao(String ca, String moiTruong, String thamSo, String loi) {
        nap("một");
        ra("mkdir -p " + kho + " && echo 1000 > " + kho + "/moc-thanh-cong");

        KetQua kq = MaySaoLuu.chay(MAY, lenh(moiTruong, thamSo));

        assertThat(kq.ma()).as(kq.ra()).isNotZero();
        assertThat(kq.ra()).contains(loi).doesNotContain(KHOA);
        assertThat(ra("cat " + kho + "/moc-thanh-cong")).isEqualTo("1000");
    }

    @Test
    @DisplayName("KT-14 · mảnh .part.minio của lần chép đứt trước bị dọn, không bị tính là một bản sao")
    void don_manh_chep_dut() {
        String ma = nap("một");
        ra("mkdir -p " + kho + "/kho/testdata && echo do > " + kho + "/kho/testdata/" + ma + ".part.minio");

        saoLuuDat();

        assertThat(ra("find " + kho + "/kho -name '*.part.minio'")).isEmpty();
    }

    @ParameterizedTest(name = "KT-15 · mốc cách đây {0} giây → mã {1}")
    @CsvSource({"3600, 0", "176000, 0", "176500, 1"})
    @DisplayName("--kiem đỏ khi bản sao cũ hơn 48 giờ")
    void kiem_theo_tuoi(int giay, int ma) {
        ra("mkdir -p " + kho + "/kho && echo $(($(date +%s) - " + giay + ")) > " + kho + "/moc-thanh-cong");
        assertThat(chay("--kiem").ma()).isEqualTo(ma);
    }

    private String nap(String noiDung) {
        byte[] b = noiDung.getBytes(StandardCharsets.UTF_8);
        String ma = Sha256.hexOf(b);
        minio.luu(ma, new ByteArrayInputStream(b), b.length);
        return ma;
    }

    private String doc(String ma) {
        try (InputStream in = minio.doc(ma)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void lamHong(String tep) {
        ra("printf X | dd of=" + tep + " bs=1 seek=2 conv=notrunc 2> /dev/null");
    }

    private void saoLuuDat() {
        KetQua kq = chay("");
        assertThat(kq.ma()).as(kq.ra()).isZero();
    }

    private KetQua chay(String thamSo) {
        return MaySaoLuu.chay(MAY, lenh("", thamSo));
    }

    private String lenh(String moiTruong, String thamSo) {
        return "OJ_TESTDATA_BACKUP_MAX_DISK=101 OJ_TESTDATA_BACKUP_DIR=" + kho + " " + moiTruong
                + " /kiem/sao-luu-testdata.sh " + thamSo;
    }

    private static String ra(String lenh) {
        return MaySaoLuu.ra(MAY, lenh);
    }
}
