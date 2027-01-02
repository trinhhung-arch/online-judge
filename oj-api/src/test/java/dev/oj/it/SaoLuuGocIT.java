package dev.oj.it;

import dev.oj.it.MaySaoLuu.KetQua;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;

import java.io.IOException;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

@DisplayName("bản gốc mỗi đêm + WAL: scripts/sao-luu-goc.sh và docs/khoi-phuc-pitr.md")
class SaoLuuGocIT {

    private static final GenericContainer<?> MAY =
            MaySaoLuu.trangBi(new GenericContainer<>("postgres:16-alpine")).withCommand("sleep", "infinity");

    private static String moc;

    /** a → bản gốc → b → mốc → c → d, tất cả đã vào kho WAL; rồi e chưa kịp vào. Chụp riêng đúng lúc ấy ra /luc-hong. */
    @BeforeAll
    static void dungDongThoiGian() throws IOException {
        MAY.start();
        ra("mkdir /wal-archive && chown postgres /wal-archive && su-exec postgres initdb --no-sync -U ojuser");
        ra("""
                su-exec postgres pg_ctl -w restart -m fast -l /tmp/postgres.log \
                    -o "-c fsync=off -c archive_mode=on -c archive_command='%s'" > /dev/null
                """.formatted(LuuWalIT.archiveCommand()));
        ra("psql -U ojuser -d postgres -c 'CREATE TABLE moc (ten text)'");
        ghi("a");
        assertThat(saoLuu("/goc", "").ma()).isZero();
        ghiVaLuu("b");
        ra("sleep 1.1");
        moc = ra("psql -U ojuser -d postgres -tAc 'SELECT now()'");
        ra("sleep 0.1");
        ghiVaLuu("c");
        ghiVaLuu("d");
        ghi("e");
        ra("mkdir /luc-hong && cp -a /wal-archive /luc-hong/kho && cp -a $PGDATA/pg_wal /luc-hong/pg_wal");
    }

    @AfterAll
    static void tat() {
        MAY.stop();
    }

    @Test
    @DisplayName("★ BG-01 · bản gốc: chỉ chủ máy đọc được, đủ tệp để dựng lại cụm, có mốc thành công")
    void ban_goc() {
        assertThat(ra("ls /goc")).matches("goc-\\d{8}-\\d{6}\\.tar\\.gz\nmoc-thanh-cong");
        assertThat(ra("find /goc -perm /077")).isEmpty();
        assertThat(ra("tar tzf /goc/*.tar.gz").lines()).contains("PG_VERSION", "backup_label", "global/pg_control");
        assertThat(kiem("/goc").ma()).isZero();
    }

    static Stream<Arguments> cacKieuHong() {
        return Stream.of(
                arguments("BG-02 · container Postgres không chạy", "", "", "DOCKER_CHAY=false", "không chạy"),
                arguments("BG-03 · pg_basebackup đứt giữa chừng", "pg_basebackup",
                        "/usr/local/bin/pg_basebackup \"$@\" | head -c 9000000; exit 1", "", "pg_basebackup hỏng"),
                arguments("BG-04 · pg_basebackup thoát 0 mà ra bản cụt", "pg_basebackup", "echo cut", "", "bản cụt"),
                arguments("BG-05 · tệp nén bị cắt đuôi", "gzip",
                        "[ \"$1\" = -t ] && exec /bin/gzip \"$@\"; /bin/gzip | { head -c 1500000; cat > /dev/null; }",
                        "", "hỏng CRC"),
                arguments("BG-06 · Postgres không lưu WAL", "psql", "echo off", "", "không phải 'on'"));
    }

    @ParameterizedTest(name = "★ {0}")
    @MethodSource("cacKieuHong")
    @DisplayName("bản gốc hỏng thì báo hỏng, bản cũ và mốc cũ còn nguyên, không để lại tệp dở")
    void hong_thi_giu_ban_cu(String ca, String lenhBiThay, String than, String moiTruong, String loi) {
        String gia = "/gia/" + ca.substring(0, 5);
        ra("mkdir -p " + gia + " " + gia + "-kho && echo cu > " + gia + "-kho/goc-20260101-031500.tar.gz && echo 1000 > "
                + gia + "-kho/moc-thanh-cong");
        String truoc = ra("cd " + gia + "-kho && ls -A && md5sum *");
        if (!lenhBiThay.isEmpty()) {
            MAY.copyFileToContainer(Transferable.of("#!/bin/sh\n" + than + "\n", 0755), gia + "/" + lenhBiThay);
        }

        KetQua kq = saoLuu(gia + "-kho", "PATH=" + gia + ":$PATH " + moiTruong);

        assertThat(kq.ma()).as(kq.ra()).isNotZero();
        assertThat(kq.ra()).contains(loi);
        assertThat(ra("cd " + gia + "-kho && ls -A && md5sum *")).isEqualTo(truoc);
    }

    @Test
    @DisplayName("★ BG-07 · giữ 3 bản gốc, và WAL còn lại đủ để đi từ bản CŨ NHẤT tới giao dịch cuối")
    void xoay_vong_khong_xoa_wal_con_can() {
        for (int i = 1; i <= 4; i++) {
            assertThat(saoLuu("/goc-xoay", "").ma()).isZero();
            ra("sleep 1.1");
            ghiVaLuu("xoay-" + i);
        }

        assertThat(ra("ls /goc-xoay/*.tar.gz").lines()).hasSize(3);
        assertThat(ra("ls /wal-archive")).as("WAL cũ hơn mọi bản gốc phải được dọn")
                .doesNotContain(ra("ls /luc-hong/kho | head -1"));
        String cuNhat = ra("ls -tr /goc-xoay/*.tar.gz | head -1");
        assertThat(khoiPhuc(cuNhat, "/wal-archive", "", "").ra()).contains("xoay-1", "xoay-2", "xoay-3", "xoay-4");
    }

    @ParameterizedTest(name = "BG-08 · mốc cách đây {0} giây → mã {1}")
    @CsvSource({"3600, 0", "176000, 0", "176500, 1"})
    @DisplayName("--kiem đỏ khi bản gốc cũ hơn 48 giờ")
    void kiem_theo_tuoi(int giay, int ma) {
        ra("mkdir -p /goc-tuoi && echo $(($(date +%s) - " + giay + ")) > /goc-tuoi/moc-thanh-cong");
        assertThat(kiem("/goc-tuoi").ma()).isEqualTo(ma);
    }

    @Test
    @DisplayName("★ BG-09 · chưa có bản gốc nào thì --kiem đỏ, dù WAL vẫn đang được lưu")
    void kiem_khi_chua_co_ban_goc() {
        assertThat(kiem("/chua-co").ma()).isNotZero();
    }

    @Test
    @DisplayName("★ PT-01 · về đúng mốc: giữ mọi giao dịch trước mốc, bỏ mọi giao dịch sau mốc")
    void ve_dung_moc() {
        assertThat(khoiPhuc("/goc/*.tar.gz", "/luc-hong/kho", moc, "").ra()).isEqualTo("a b");
    }

    @Test
    @DisplayName("★ PT-02 · mất cả ổ đĩa: về được giao dịch cuối cùng đã vào kho WAL")
    void mat_o_dia() {
        assertThat(khoiPhuc("/goc/*.tar.gz", "/luc-hong/kho", "", "").ra()).isEqualTo("a b c d");
    }

    @Test
    @DisplayName("★ PT-03 · Postgres sập mà ổ đĩa còn: chép thêm pg_wal thì không mất giao dịch nào")
    void sap_nhung_o_dia_con() {
        String chepThem = "cp -a /luc-hong/pg_wal/. /moi/pg_wal/";
        assertThat(khoiPhuc("/goc/*.tar.gz", "/luc-hong/kho", "", chepThem).ra()).isEqualTo("a b c d e");
    }

    @Test
    @DisplayName("★ PT-04 · mốc muộn hơn mọi thứ trong kho thì dừng và báo, không lặng lẽ mở ra dữ liệu thiếu")
    void moc_ngoai_kho() {
        KetQua kq = khoiPhuc("/goc/*.tar.gz", "/luc-hong/kho", "2099-01-01 00:00:00+07", "");
        assertThat(kq.ma()).isNotZero();
        assertThat(kq.ra()).contains("recovery ended before configured recovery target was reached");
    }

    @Test
    @DisplayName("★ KW-01 · WAL đang vào kho và có bản gốc thì kiem-wal.sh xanh")
    void kiem_wal_khoe() {
        KetQua kq = MaySaoLuu.chay(MAY, kiemWal(""));
        assertThat(kq.ma()).as(kq.ra()).isZero();
    }

    static Stream<Arguments> cacKieuWalHong() {
        return Stream.of(
                arguments("KW-02 · chưa có bản gốc", "", "OJ_BASEBACKUP_DIR=/chua-co", "KHÔNG PITR được"),
                arguments("KW-03 · Postgres không lưu WAL",
                        "mkdir -p /gia/kw; printf '#!/bin/sh\necho off\n' > /gia/kw/psql; chmod +x /gia/kw/psql;",
                        "PATH=/gia/kw:$PATH", "WAL KHÔNG được lưu"),
                arguments("KW-04 · kho WAL không ghi được bởi user postgres",
                        "chown root /wal-archive; trap 'chown postgres /wal-archive' EXIT;", "", "KHÔNG ghi được"),
                arguments("KW-05 · pg_wal phình quá trần", "", "OJ_PG_WAL_MAX_MB=1", "WAL ĐANG TÍCH TỤ"),
                arguments("KW-06 · container Postgres không chạy", "", "DOCKER_CHAY=false", "không chạy"));
    }

    @ParameterizedTest(name = "★ {0}")
    @MethodSource("cacKieuWalHong")
    @DisplayName("kiem-wal.sh đỏ và nói đúng chỗ hỏng")
    void kiem_wal_hong(String ca, String chuanBi, String moiTruong, String loi) {
        KetQua kq = MaySaoLuu.chay(MAY, chuanBi + " " + kiemWal(moiTruong));
        assertThat(kq.ma()).as(kq.ra()).isNotZero();
        assertThat(kq.ra()).contains(loi);
    }

    private static String kiemWal(String moiTruong) {
        return "OJ_DB_NAME=postgres OJ_WAL_ARCHIVE_DIR=/wal-archive OJ_BASEBACKUP_DIR=/goc " + moiTruong
                + " /kiem/kiem-wal.sh";
    }

    /** Bước 3 của docs/khoi-phuc-pitr.md: bung bản gốc, phát lại WAL bằng đúng restore_command ghi trong tài liệu. */
    private static KetQua khoiPhuc(String banGoc, String khoWal, String den, String chepThem) {
        KetQua kq = MaySaoLuu.chay(MAY, """
                rm -rf /moi /tmp/moi.log && mkdir -m 700 /moi && tar xzf %s -C /moi && touch /moi/recovery.signal || exit 2
                %s
                chown -R postgres /moi
                hoi() { psql -p 5433 -U ojuser -d postgres -tAc "$1" 2> /dev/null; }
                su-exec postgres pg_ctl -D /moi -l /tmp/moi.log -t 30 start -o "-p 5433 -c fsync=off -c archive_mode=on \
                    -c restore_command='%s' -c recovery_target_action=promote %s" > /dev/null 2>&1
                until [ "$(hoi 'SELECT pg_is_in_recovery()')" = f ]; do
                    su-exec postgres pg_ctl -D /moi status > /dev/null || { cat /tmp/moi.log; exit 1; }
                    sleep 0.1
                done
                hoi "SELECT string_agg(ten, ' ' ORDER BY ten) FROM moc"
                su-exec postgres pg_ctl -D /moi -m immediate stop > /dev/null
                """.formatted(banGoc, chepThem, MaySaoLuu.trich("docs/khoi-phuc-pitr.md", "restore_command='([^']+)'")
                .replace("/wal-archive", khoWal),
                den.isEmpty() ? "" : "-c recovery_target_time='" + den + "'"));
        return new KetQua(kq.ma(), kq.ra().trim());
    }

    private static void ghi(String ten) {
        ra("echo \"INSERT INTO moc VALUES (:'ten')\" | psql -q -v ON_ERROR_STOP=1 -v ten=" + ten
                + " -U ojuser -d postgres");
    }

    private static void ghiVaLuu(String ten) {
        ghi(ten);
        String segment = ra("psql -U ojuser -d postgres -tAc 'SELECT pg_walfile_name(pg_switch_wal())'");
        DiemHenSql.cho(() -> MaySaoLuu.chay(MAY, "test -f /wal-archive/" + segment + ".gz").ma() == 0);
    }

    private static KetQua saoLuu(String kho, String moiTruong) {
        return MaySaoLuu.chay(MAY, "OJ_DB_NAME=postgres OJ_WAL_ARCHIVE_DIR=/wal-archive OJ_BASEBACKUP_DIR=" + kho + " "
                + moiTruong + " /kiem/sao-luu-goc.sh");
    }

    private static KetQua kiem(String kho) {
        return MaySaoLuu.chay(MAY, "OJ_BASEBACKUP_DIR=" + kho + " /kiem/sao-luu-goc.sh --kiem");
    }

    private static String ra(String lenh) {
        return MaySaoLuu.ra(MAY, lenh);
    }
}
