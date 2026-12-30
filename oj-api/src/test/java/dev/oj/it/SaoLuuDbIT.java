package dev.oj.it;

import dev.oj.it.MaySaoLuu.KetQua;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

@DisplayName("pg_dump mỗi 15 phút: scripts/sao-luu-db.sh")
class SaoLuuDbIT {

    private static final PostgreSQLContainer MAY = MaySaoLuu.cumCoDuLieu();
    private static final AtomicInteger SO = new AtomicInteger();

    private final String db = "sl_" + SO.incrementAndGet();
    private final String kho = "/sao-luu/" + db;

    @AfterAll
    static void tat() {
        MAY.stop();
    }

    @BeforeEach
    void nhanBanDbMau() {
        ra("createdb -U ojuser -T goc " + db);
    }

    @Test
    @DisplayName("★ SL-01 · sao lưu xong thì có bản theo giờ, bản theo ngày và mốc thành công; chỉ chủ máy đọc được")
    void sao_luu_xong() {
        saoLuuDat();

        assertThat(ra("ls " + kho + "/gio")).matches("oj-\\d{8}-\\d{4}\\.dump");
        assertThat(ra("ls " + kho + "/ngay")).matches("oj-\\d{8}\\.dump");
        assertThat(ra("cmp " + kho + "/gio/*.dump " + kho + "/ngay/*.dump")).isEmpty();
        assertThat(ra("find " + kho + " -perm /077")).as("người khác trên máy đọc được bản sao").isEmpty();
        assertThat(kiem().ma()).as("--kiem ngay sau khi sao lưu xong").isZero();

        String banNgay = ra("md5sum " + kho + "/ngay/*.dump");
        saoLuuDat();
        assertThat(ra("md5sum " + kho + "/ngay/*.dump")).as("bản ngày là bản ĐẦU TIÊN của ngày").isEqualTo(banNgay);
    }

    static Stream<Arguments> cacKieuHong() {
        return Stream.of(
                arguments("SL-02 · container Postgres không chạy", "DOCKER_CHAY=false", "", "không chạy"),
                arguments("SL-03 · DB không tồn tại", "OJ_DB_NAME=khong_co", "", "does not exist"),
                arguments("SL-04 · pg_dump đứt giữa chừng", "",
                        "/usr/local/bin/pg_dump \"$@\" | head -c 100000; exit 1", "pg_dump hỏng"),
                arguments("SL-05 · pg_dump thoát 0 mà ra tệp rác", "", "head -c 50000 /dev/urandom", "dump hỏng"),
                arguments("SL-06 · pg_dump thoát 0 mà ra tệp cụt", "", "head -c 39999 /dev/zero", "dưới ngưỡng"));
    }

    @ParameterizedTest(name = "★ {0}")
    @MethodSource("cacKieuHong")
    @DisplayName("sao lưu hỏng thì báo hỏng, bản cũ còn nguyên, không để lại tệp dở")
    void hong_thi_giu_ban_cu(String ca, String moiTruong, String pgDumpGia, String loi) {
        saoLuuDat();
        ra("echo 1000 > " + kho + "/moc-thanh-cong");
        String truoc = hienTrang();
        if (!pgDumpGia.isEmpty()) {
            MAY.copyFileToContainer(Transferable.of("#!/bin/sh\n" + pgDumpGia + "\n", 0755), "/gia/" + db + "/pg_dump");
        }

        KetQua kq = saoLuu("PATH=/gia/" + db + ":$PATH " + moiTruong);

        assertThat(kq.ma()).as(kq.ra()).isNotZero();
        assertThat(kq.ra()).contains(loi);
        assertThat(hienTrang()).isEqualTo(truoc);
    }

    @Test
    @DisplayName("★ SL-07 · đĩa đầy giữa lúc ghi thì báo hỏng, không để lại tệp cụt mang tên một bản tốt")
    void dia_day() {
        String dia = MaySaoLuu.DIA_NHO;
        ra("head -c 800k /dev/zero > " + dia + "/chiem");

        KetQua kq = saoLuu("OJ_BACKUP_DIR=" + dia);

        assertThat(kq.ma()).as(kq.ra()).isNotZero();
        assertThat(ra("find " + dia + " -type f")).isEqualTo(dia + "/chiem");
    }

    @ParameterizedTest(name = "★ SL-08 · thiếu {0}")
    @ValueSource(strings = {"users", "problems", "submissions", "judge_queue", "testcases"})
    @DisplayName("dump thiếu một bảng cốt lõi thì bị từ chối, và câu báo nêu đúng bảng")
    void thieu_bang(String bang) {
        ra("echo 'DROP TABLE :\"bang\" CASCADE' | psql -q -v ON_ERROR_STOP=1 -v bang=" + bang
                + " -U ojuser -d " + db);

        KetQua kq = saoLuu("");

        assertThat(kq.ma()).as(kq.ra()).isNotZero();
        assertThat(kq.ra()).contains("thiếu dữ liệu bảng: " + bang + ".");
        assertThat(ra("ls -A " + kho + "/gio")).isEmpty();
    }

    @Test
    @DisplayName("★ SL-09 · bằng đúng 50% bản trước thì nhận, kém một chút thì từ chối, giữ lại để xem tay")
    void nguong_so_voi_ban_truoc() {
        saoLuuDat();
        long byteMoi = byteBanMoiNhat();

        banTruocNang(2 * byteMoi);
        saoLuuDat();

        banTruocNang(2 * byteMoi + 1);
        KetQua kq = saoLuu("");
        assertThat(kq.ma()).as(kq.ra()).isNotZero();
        assertThat(ra("ls " + kho + "/gio")).as("vòng xoay chỉ còn bản trước").isEqualTo("oj-20260101-0000.dump");
        assertThat(ra("ls -A " + kho + "/gio").lines()).as("bản nghi ngờ còn đó để xem tay").hasSize(2);
    }

    @Test
    @DisplayName("SL-10 · đúng ngưỡng kích thước tối thiểu thì nhận, thiếu một byte thì từ chối")
    void nguong_byte() {
        saoLuuDat();
        long byteMoi = byteBanMoiNhat();

        assertThat(saoLuu("OJ_BACKUP_MIN_BYTES=" + byteMoi).ma()).isZero();
        assertThat(saoLuu("OJ_BACKUP_MIN_BYTES=" + (byteMoi + 1)).ma()).isNotZero();
    }

    @Test
    @DisplayName("★ SL-11 · giữ 7 bản theo giờ và 4 bản theo ngày; bản ngày còn đọc được khi bản giờ sinh ra nó bị xoá")
    void xoay_vong() {
        saoLuuDat();
        ra("""
                cd %s
                mv gio/oj-*.dump gio/oj-20260103-0000.dump && mv ngay/oj-*.dump ngay/oj-20260103.dump
                touch -d '2026-01-03 00:00:00' gio/oj-20260103-0000.dump
                for i in 1 2 3 4 5 6 7 8; do
                    echo cu > gio/oj-20260104-000$i.dump; touch -d "2026-01-04 00:0$i:00" gio/oj-20260104-000$i.dump
                done
                for i in 1 2 4 5; do
                    echo cu > ngay/oj-2026010$i.dump; touch -d "2026-01-0$i 00:00:00" ngay/oj-2026010$i.dump
                done
                """.formatted(kho));

        saoLuuDat();

        assertThat(ra("ls " + kho + "/gio").lines()).hasSize(7)
                .contains("oj-20260104-0003.dump", "oj-20260104-0008.dump")
                .doesNotContain("oj-20260103-0000.dump", "oj-20260104-0002.dump");
        assertThat(ra("ls " + kho + "/ngay").lines()).hasSize(4)
                .contains("oj-20260103.dump").doesNotContain("oj-20260102.dump");
        ra("pg_restore -f /dev/null " + kho + "/ngay/oj-20260103.dump");
    }

    @ParameterizedTest(name = "SL-12 · mốc cách đây {0} giây → mã {1}")
    @CsvSource({"1190, 0", "1250, 0", "1265, 1", "90000, 1"})
    @DisplayName("--kiem đỏ khi quá 20 phút không có bản mới")
    void kiem_theo_tuoi(int giay, int ma) {
        ra("mkdir -p " + kho + " && echo $(($(date +%s) - " + giay + ")) > " + kho + "/moc-thanh-cong");
        assertThat(kiem().ma()).isEqualTo(ma);
    }

    @Test
    @DisplayName("★ SL-13 · chưa từng sao lưu, hoặc tệp mốc rỗng vì đĩa đầy, thì --kiem đỏ")
    void kiem_khi_khong_co_moc() {
        assertThat(kiem().ma()).as("chưa có tệp mốc").isNotZero();
        ra("mkdir -p " + kho + " && : > " + kho + "/moc-thanh-cong");
        assertThat(kiem().ma()).as("tệp mốc rỗng").isNotZero();
    }

    @Test
    @DisplayName("★ SL-14 · sao lưu giữa lúc đang có người nộp: bài nào có trong bản sao thì có cả hàng đợi của nó")
    void dang_co_nguoi_nop() {
        MAY.copyFileToContainer(Transferable.of("""
                BEGIN;
                INSERT INTO submissions (user_id, problem_id, language_id, source_sha256, source_bytes)
                SELECT 1, 1, 1, sha256, byte_size FROM source_blobs LIMIT 1 RETURNING id \\gset
                SELECT pg_sleep(0.02);
                INSERT INTO judge_queue (submission_id) VALUES (:id);
                COMMIT;
                """), "/nop.sql");
        ra("for i in 1 2 3 4; do (until [ -e /tmp/dung ]; do psql -q -U ojuser -d " + db
                + " -f /nop.sql; done) > /dev/null 2>&1 & done");
        try {
            DiemHenSql.cho(() -> soBai(db) >= 3010);
            saoLuuDat();
        } finally {
            ra("touch /tmp/dung");
        }

        ra("createdb -U ojuser " + db + "_kp && pg_restore -U ojuser -d " + db + "_kp " + kho + "/gio/*.dump");
        assertThat(soBai(db + "_kp")).as("bản sao chụp giữa lúc đang nộp").isGreaterThanOrEqualTo(3010)
                .isLessThanOrEqualTo(soBai(db));
        assertThat(ra("psql -U ojuser -d " + db + """
                _kp -tAc "SELECT count(*) FROM submissions s WHERE status <> 'DONE'
                             AND NOT EXISTS (SELECT 1 FROM judge_queue q WHERE q.submission_id = s.id)"
                """)).as("bài chưa chấm mà mất chỗ trong hàng đợi").isEqualTo("0");
    }

    @Test
    @DisplayName("SL-15 · có khai nơi cất ngoài máy thì đẩy đúng bản vừa tạo lên đó")
    void day_ra_ngoai_may() {
        MAY.copyFileToContainer(
                Transferable.of("#!/bin/sh\necho \"$@\" > /tmp/rclone\n", 0755), "/gia/" + db + "/rclone");

        KetQua kq = saoLuu("PATH=/gia/" + db + ":$PATH OJ_BACKUP_RCLONE_DICH=may-khac:oj");

        assertThat(kq.ma()).as(kq.ra()).isZero();
        assertThat(ra("cat /tmp/rclone")).isEqualTo("copy " + ra("ls " + kho + "/gio/oj-*.dump") + " may-khac:oj");
    }

    @Test
    @DisplayName("★ SL-23 · mục lục dài hơn một lượt ghi vào đường ống: bản đủ bảng không bị từ chối oan")
    void muc_luc_dai() {
        MAY.copyFileToContainer(Transferable.of("""
                #!/bin/sh
                /usr/local/bin/pg_restore "$@" && seq 50000 | sed 's/^/;/'
                """, 0755), "/gia/" + db + "/pg_restore");

        KetQua kq = saoLuu("PATH=/gia/" + db + ":$PATH");

        assertThat(kq.ma()).as(kq.ra()).isZero();
    }

    private int soBai(String ten) {
        return Integer.parseInt(ra("psql -U ojuser -d " + ten + " -tAc 'SELECT count(*) FROM submissions'"));
    }

    private void banTruocNang(long soByte) {
        ra("rm -f " + kho + "/gio/* && head -c " + soByte + " /dev/zero > " + kho + "/gio/oj-20260101-0000.dump");
    }

    private long byteBanMoiNhat() {
        return Long.parseLong(ra("wc -c < $(ls -t " + kho + "/gio/oj-*.dump | head -1)"));
    }

    private String hienTrang() {
        return ra("cd " + kho + " && ls -A gio ngay && md5sum gio/* ngay/* moc-thanh-cong");
    }

    private void saoLuuDat() {
        KetQua kq = saoLuu("");
        assertThat(kq.ma()).as(kq.ra()).isZero();
    }

    private KetQua saoLuu(String moiTruong) {
        return MaySaoLuu.chay(MAY, "OJ_DB_NAME=" + db + " OJ_BACKUP_DIR=" + kho + " " + moiTruong
                + " /kiem/sao-luu-db.sh");
    }

    private KetQua kiem() {
        return MaySaoLuu.chay(MAY, "OJ_BACKUP_DIR=" + kho + " /kiem/sao-luu-db.sh --kiem");
    }

    private static String ra(String lenh) {
        return MaySaoLuu.ra(MAY, lenh);
    }
}
