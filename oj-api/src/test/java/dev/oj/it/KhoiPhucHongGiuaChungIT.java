package dev.oj.it;

import dev.oj.it.MaySaoLuu.KetQua;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("khôi phục thật không xong thì database đang có vẫn nguyên: scripts/khoi-phuc-db.sh --that")
class KhoiPhucHongGiuaChungIT {

    private static final PostgreSQLContainer MAY = MaySaoLuu.cumCoDuLieu();
    private static final AtomicInteger SO = new AtomicInteger();

    private final String db = "hong_" + SO.incrementAndGet();
    private final String kho = "/sao-luu/" + db;
    private String banSao;
    private String truoc;

    @AfterAll
    static void tat() {
        MAY.stop();
    }

    @BeforeEach
    void saoLuuRoiCoThemNguoi() {
        ra("createdb -U ojuser -T goc " + db);
        banSao = saoLuu();
        ra("psql -U ojuser -d " + db + " -c \"INSERT INTO users (handle, display_name) VALUES ('sau-sao-luu', 'x')\"");
        truoc = MaySaoLuu.noiDung(MAY, db);
    }

    @ParameterizedTest(name = "★ KP-15 · {0}")
    @CsvSource({"tệp rác, head -c 300000 /dev/urandom", "bản sao của database khác, pg_dump -U ojuser -Fc postgres"})
    @DisplayName("đưa nhầm tệp")
    void dua_nham_tep(String ca, String lenhTaoTep) {
        ra(lenhTaoTep + " > /tmp/nham.dump");

        vanNguyen(khoiPhuc("", "/tmp/nham.dump"), "KHÔNG TRỌN VẸN");
    }

    @Test
    @DisplayName("★ KP-16, KP-20 · tệp bị cụt; job 15 phút chạy tiếp, rồi khôi phục lần hai thì đủ dữ liệu")
    void tep_cut_roi_lam_lai() {
        ra("head -c $(($(wc -c < " + banSao + ") * 75 / 100)) " + banSao + " > /tmp/cut.dump");

        vanNguyen(khoiPhuc("", "/tmp/cut.dump"), "KHÔNG TRỌN VẸN");

        saoLuu();
        KetQua lanHai = khoiPhuc("", "");
        assertThat(lanHai.ma()).as(lanHai.ra()).isZero();
        assertThat(MaySaoLuu.noiDung(MAY, db)).isEqualTo(truoc);
    }

    @Test
    @DisplayName("★ KP-21 · API chưa dừng: từ chối trước khi hỏi, nói rõ ai đang nối")
    void api_chua_dung() throws SQLException {
        try (Connection api = DriverManager.getConnection(
                MaySaoLuu.jdbcUrl(MAY, db), MAY.getUsername(), MAY.getPassword())) {
            assertThat(api.isValid(1)).isTrue();

            vanNguyen(khoiPhuc("", ""), "nối vào '" + db + "': PostgreSQL JDBC Driver.");
        }
    }

    @ParameterizedTest(name = "★ KP-23 · nối vào {0}")
    @CsvSource({"database đang có, ''", "bản đang dựng, _dientap"})
    @DisplayName("có chương trình nối vào giữa lúc đang dựng bản sao: không đổi tên nào cả")
    void noi_vao_giua_chung(String ca, String duoi) {
        MAY.copyFileToContainer(Transferable.of("""
                #!/bin/sh
                psql -U ojuser -d %s -c 'SELECT pg_sleep(30)' < /dev/null > /dev/null 2>&1 &
                exec /usr/local/bin/pg_restore "$@"
                """.formatted(db + duoi), 0755), "/gia/pg_restore");

        vanNguyen(khoiPhuc("PATH=/gia:$PATH", ""), "is being accessed by other users");
    }

    @Test
    @DisplayName("★ KP-26 · bản sao trống một bảng mà database đang có thì không: từ chối; máy trắng thì vẫn nhận")
    void ban_sao_trong_mot_bang() {
        ra("createdb -U ojuser -T goc nguon && psql -q -U ojuser -d nguon -c 'TRUNCATE judge_runs CASCADE'");
        ra("pg_dump -U ojuser -Fc nguon > /tmp/trong-bang.dump && dropdb -U ojuser nguon");

        vanNguyen(khoiPhuc("", "/tmp/trong-bang.dump"), "KHÔNG TRỌN VẸN");

        ra("dropdb -U ojuser " + db);
        KetQua mayTrang = khoiPhuc("", "/tmp/trong-bang.dump");
        assertThat(mayTrang.ma()).as(mayTrang.ra()).isZero();
    }

    @ParameterizedTest(name = "★ KP-27 · {0}")
    @CsvSource({"đĩa của container, PGDATA", "đĩa của máy, HOME"})
    @DisplayName("không đủ chỗ cho bản thứ hai: từ chối trước khi dựng, vì hết đĩa giữa chừng thì cả Postgres có thể tắt")
    void khong_du_cho(String ca, String bien) {
        vanNguyen(khoiPhuc(bien + "=" + MaySaoLuu.DIA_NHO, ""), "Dọn chỗ rồi chạy lại");
    }

    @Test
    @DisplayName("★ SL-24 · khôi phục bản nhỏ hơn hẳn bản sao mới nhất: lệnh sao lưu in ở bước 3 vẫn tạo được bản mới")
    void sao_luu_sau_khi_khoi_phuc_ban_nho_hon() {
        ra("truncate -s 50M " + kho + "/gio/oj-20991231-2359.dump");
        KetQua kq = khoiPhuc("", banSao);

        Matcher buoc3 = Pattern.compile("3\\. (.*sao-luu-db\\.sh)").matcher(kq.ra());
        assertThat(buoc3.find()).as(kq.ra()).isTrue();
        ra("ln -sfn /kiem /scripts && cd / && OJ_BACKUP_DIR=" + kho + " " + buoc3.group(1));
    }

    private void vanNguyen(KetQua kq, String lyDo) {
        assertThat(kq.ma()).as(kq.ra()).isNotZero();
        assertThat(kq.ra()).contains(lyDo);
        assertThat(MaySaoLuu.noiDung(MAY, db)).isEqualTo(truoc);
        assertThat(ra("psql -U ojuser -d postgres -tAc 'SELECT datname FROM pg_database'").lines())
                .as("database tạm phải được dọn").doesNotContain(db + "_dientap");
    }

    private String saoLuu() {
        ra("OJ_DB_NAME=" + db + " OJ_BACKUP_DIR=" + kho + " /kiem/sao-luu-db.sh");
        return ra("ls -t " + kho + "/gio/oj-*.dump | head -1");
    }

    private KetQua khoiPhuc(String moiTruong, String tep) {
        return MaySaoLuu.goTrongTerminal(MAY, "OJ_DB_NAME=" + db + " OJ_BACKUP_DIR=" + kho + " " + moiTruong
                + " /kiem/khoi-phuc-db.sh --that " + tep, db);
    }

    private static String ra(String lenh) {
        return MaySaoLuu.ra(MAY, lenh);
    }
}
