package dev.oj.it;

import dev.oj.it.MaySaoLuu.KetQua;
import dev.oj.judging.application.port.JudgeQueueRepository.ReapedJob;
import dev.oj.judging.infrastructure.JdbcJudgeQueueRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

@DisplayName("khôi phục từ pg_dump: scripts/khoi-phuc-db.sh")
class KhoiPhucDbIT {

    private static final PostgreSQLContainer MAY = MaySaoLuu.cumCoDuLieu();
    private static final AtomicInteger SO = new AtomicInteger();

    private final String db = "kp_" + SO.incrementAndGet();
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
    @DisplayName("★ KP-01 · diễn tập: bản sao đạt, DB đang chạy không đổi một dòng, DB tạm được dọn")
    void dien_tap() {
        saoLuu();
        themNguoi();
        String dangChay = noiDung();

        KetQua kq = chay("");

        assertThat(kq.ma()).as(kq.ra()).isZero();
        assertThat(kq.ra()).contains("Diễn tập đạt").doesNotContain("chưa tới một nửa");
        assertThat(noiDung()).isEqualTo(dangChay);
        assertThat(coDb(db + "_dientap")).as("DB tạm còn sót").isFalse();
    }

    @ParameterizedTest(name = "★ {0}")
    @CsvSource({"KP-18 · chính database ấy, ''", "KP-25 · một database khác, _khac"})
    @DisplayName("diễn tập khi máy còn đặt OJ_DB_DRILL_NAME trỏ vào một database thật: không database nào bị xoá")
    void ten_dien_tap_la_database_that(String ca, String duoi) {
        ra("createdb -U ojuser -T goc " + db + "_khac");
        saoLuu();

        KetQua kq = MaySaoLuu.chay(MAY, lenh("OJ_DB_DRILL_NAME=" + db + duoi, ""));

        assertThat(kq.ma()).as(kq.ra()).isZero();
        assertThat(noiDung()).isEqualTo(MaySaoLuu.noiDung(MAY, db + "_khac"));
    }

    @ParameterizedTest(name = "★ KP-02 · còn {0}% đầu tệp")
    @ValueSource(ints = {99, 70, 40, 5})
    @DisplayName("diễn tập với bản sao bị cụt đuôi thì báo hỏng, DB đang chạy không đổi")
    void dien_tap_ban_sao_cut(int phanTram) {
        String tep = saoLuu();
        String dangChay = noiDung();
        ra("head -c $(($(wc -c < " + tep + ") * " + phanTram + " / 100)) " + tep + " > /tmp/cut.dump");

        KetQua kq = chay("/tmp/cut.dump");

        assertThat(kq.ma()).as(kq.ra()).isNotZero();
        assertThat(kq.ra()).contains("KHÔNG KHÔI PHỤC TRỌN VẸN");
        assertThat(noiDung()).isEqualTo(dangChay);
        assertThat(coDb(db + "_dientap")).isFalse();
    }

    static Stream<Arguments> cacLoiGoSai() {
        return Stream.of(
                arguments("KP-03 · không có bản sao nào", "OJ_BACKUP_DIR=/trong", "", "Không có bản sao lưu nào"),
                arguments("KP-04 · gõ sai tên tham số", "", "--thật", "Tham số lạ"),
                arguments("KP-05 · quên hai gạch trước tham số", "", "that", "Không thấy file"),
                arguments("KP-06 · container Postgres không chạy", "DOCKER_CHAY=false", "--that", "không chạy"),
                arguments("KP-07 · khôi phục thật khi không có terminal", "", "--that", "Không có terminal"),
                arguments("KP-21 · worker chưa dừng", "WORKER_CHAY=true", "--that", "docker stop oj-worker"));
    }

    @ParameterizedTest(name = "★ {0}")
    @MethodSource("cacLoiGoSai")
    @DisplayName("gọi sai thì dừng, không đụng DB đang chạy")
    void goi_sai_thi_dung(String ca, String moiTruong, String thamSo, String loi) {
        saoLuu();
        themNguoi();
        String dangChay = noiDung();

        KetQua kq = MaySaoLuu.chay(MAY, lenh(moiTruong, thamSo));

        assertThat(kq.ma()).as(kq.ra()).isNotZero();
        assertThat(kq.ra()).contains(loi);
        assertThat(noiDung()).isEqualTo(dangChay);
    }

    @ParameterizedTest(name = "★ KP-08 · gõ {0}")
    @ValueSource(strings = {"", "y", "yes", "ojdb", "KP"})
    @DisplayName("khôi phục thật mà không gõ đúng tên database thì không làm gì")
    void go_sai_ten_database(String traLoi) {
        saoLuu();
        themNguoi();
        String dangChay = noiDung();

        KetQua kq = MaySaoLuu.goTrongTerminal(MAY, lenh("", "--that"), traLoi);

        assertThat(kq.ma()).as(kq.ra()).isNotZero();
        assertThat(kq.ra()).contains("Không khớp. Không làm gì cả.");
        assertThat(noiDung()).isEqualTo(dangChay);
    }

    @Test
    @DisplayName("★ KP-09 · khôi phục thật: mọi bảng, sequence, quyền về đúng lúc sao lưu; database cũ giữ lại nguyên vẹn")
    void khoi_phuc_that() {
        ra("psql -U ojuser -d " + db + " -c 'ALTER TABLE flyway_schema_history OWNER TO oj_migrator'");
        saoLuu();
        String noiDungLucSaoLuu = noiDung();
        String luocDoLucSaoLuu = MaySaoLuu.luocDo(MAY, db);
        themNguoi();
        String truocKhoiPhuc = noiDung();
        ra("createdb -U ojuser " + db + "_dientap"); // lượt trước bị ngắt giữa chừng để lại

        KetQua kq = khoiPhucThat("");

        assertThat(kq.ma()).as(kq.ra()).isZero();
        assertThat(kq.ra()).as("KP-22").contains("OJ_JWT_SECRET");
        assertThat(noiDung()).isEqualTo(noiDungLucSaoLuu);
        assertThat(MaySaoLuu.luocDo(MAY, db)).as("KP-24: kể cả chủ của từng bảng").isEqualTo(luocDoLucSaoLuu);

        Matcher xoaDbCu = Pattern.compile("docker exec oj-postgres dropdb -U ojuser (\\w+)").matcher(kq.ra());
        assertThat(xoaDbCu.find()).as(kq.ra()).isTrue();
        String dbCu = xoaDbCu.group(1);
        assertThat(MaySaoLuu.noiDung(MAY, dbCu)).as("KP-17: dữ liệu sau lần sao lưu cuối").isEqualTo(truocKhoiPhuc);
        ra(xoaDbCu.group());
        assertThat(coDb(dbCu)).as("lệnh dọn mà script in ra phải dọn được").isFalse();
        assertThat(coDb(db + "_dientap")).isFalse();
    }

    @Test
    @DisplayName("★ KP-10 · bài đang chấm dở lúc sao lưu: sau khi khôi phục, reaper trả nó về hàng đợi")
    void bai_dang_cham_do_duoc_cham_lai() {
        ra("psql -U ojuser -d " + db + """
                 -c "UPDATE judge_queue SET lease_until = now() - interval '1 second' WHERE claimed_at IS NOT NULL"
                """);
        saoLuu();
        assertThat(khoiPhucThat("").ma()).isZero();
        JdbcClient jdbc = JdbcClient.create(new DriverManagerDataSource(
                MaySaoLuu.jdbcUrl(MAY, db), MAY.getUsername(), MAY.getPassword()));

        assertThat(new JdbcJudgeQueueRepository(jdbc, jdbc).reapExpired(3)).hasSize(1)
                .extracting(ReapedJob::submissionId).containsExactly(3002L);
        assertThat(jdbc.sql("""
                SELECT count(*) FROM submissions s
                  LEFT JOIN judge_queue q ON q.submission_id = s.id AND q.claimed_at IS NULL
                 WHERE s.status <> 'DONE' AND q.submission_id IS NULL
                """).query(Integer.class).single()).as("bài chưa chấm mà không có chỗ chờ").isZero();
    }

    @Test
    @DisplayName("★ KP-11 · cụm mới dựng: thiếu role thì báo hỏng, tạo role bằng init script rồi chạy lại thì trọn vẹn")
    void cum_moi_dung() throws Exception {
        String tep = saoLuu();
        byte[] banSao = MAY.copyFileFromContainer(tep, InputStream::readAllBytes);
        try (PostgreSQLContainer cumMoi = MaySaoLuu.cumMoi()) {
            MaySaoLuu.ra(cumMoi, "dropuser -U ojuser oj_app");
            cumMoi.copyFileToContainer(Transferable.of(banSao), "/oj.dump");

            KetQua thieuRole = MaySaoLuu.goTrongTerminal(cumMoi, lenh("", "--that /oj.dump"), db);
            assertThat(thieuRole.ma()).isNotZero();
            assertThat(thieuRole.ra()).contains("role \"oj_app\" does not exist", "KHÔNG TRỌN VẸN");

            MaySaoLuu.ra(cumMoi, "psql -U ojuser -d postgres -f /docker-entrypoint-initdb.d/01-roles.sql");
            KetQua duRole = MaySaoLuu.goTrongTerminal(cumMoi, lenh("", "--that /oj.dump"), db);
            assertThat(duRole.ma()).as(duRole.ra()).isZero();
            assertThat(duRole.ra()).as("máy trắng chưa có database nào để giữ lại").doesNotContain("_cu_");
            assertThat(MaySaoLuu.noiDung(cumMoi, db)).isEqualTo(noiDung());
            assertThat(MaySaoLuu.luocDo(cumMoi, db)).isEqualTo(MaySaoLuu.luocDo(MAY, db));
        }
    }

    @ParameterizedTest(name = "★ KP-12 · bản sao chụp ở V{0} → {1} migration chạy thêm")
    @CsvSource({"17, 1", "18, 0"})
    @DisplayName("khôi phục bản sao cũ rồi bật API: Flyway chạy nốt phần thiếu, dữ liệu không mất")
    void ban_sao_tu_phien_ban_cu(String phienBan, int canChay) {
        ra("dropdb -U ojuser " + db + " && createdb -U ojuser " + db);
        var cauHinh = MaySaoLuu.flyway(MAY, db).locations("classpath:db/migration");
        cauHinh.target(phienBan).load().migrate();
        themNguoi();
        saoLuu();
        assertThat(khoiPhucThat("").ma()).isZero();

        var flyway = cauHinh.target("latest").load();
        long daChay = flyway.migrate().migrations.stream().filter(m -> !m.version.isEmpty()).count();

        assertThat(daChay).isEqualTo(canChay);
        assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
        assertThat(ra("psql -U ojuser -d " + db + " -tAc 'SELECT handle FROM users'")).isEqualTo("sau-sao-luu");
    }

    @Test
    @DisplayName("★ KP-13 · bản API mới đã nâng schema rồi phải lùi về jar cũ: Flyway của jar cũ không chặn khởi động")
    void lui_ve_jar_cu(@TempDir Path migrationCuaJarCu) throws IOException {
        String banMoi = "V" + MaySaoLuu.flyway(MAY, db).load().info().current().getVersion() + "__";
        try (Stream<Path> tep = Files.list(Path.of("src", "main", "resources", "db", "migration"))) {
            for (Path p : tep.filter(p -> !p.getFileName().toString().startsWith(banMoi)).toList()) {
                Files.copy(p, migrationCuaJarCu.resolve(p.getFileName()));
            }
        }
        String truoc = noiDung();

        var ketQua = MaySaoLuu.flyway(MAY, db)
                .locations("filesystem:" + migrationCuaJarCu, "classpath:db/dev-seed").load().migrate();

        assertThat(ketQua.success).isTrue();
        assertThat(ketQua.migrationsExecuted).isZero();
        assertThat(noiDung()).isEqualTo(truoc);
    }

    @ParameterizedTest(name = "★ {0}")
    @CsvSource(delimiter = '|', textBlock = """
            KP-14 · trống một bảng: hỏng | TRUNCATE judge_runs CASCADE | 1 | ✗ judge_runs +0 +3000
            KP-19 · 302/3002 bài nộp: đánh dấu | DELETE FROM submissions WHERE id BETWEEN 301 AND 3000 | 0 | ! submissions +302 +3002 +←
            """)
    @DisplayName("bản sao đọc được nhưng thiếu dòng: diễn tập chỉ đúng bảng")
    void ban_sao_thieu_dong(String ca, String xoaBot, int ma, String dongPhaiThay) {
        ra("psql -U ojuser -d " + db + " -c 'DELETE FROM judge_run_subtasks' -c 'DELETE FROM judge_runs WHERE submission_id > 300'"
                + " -c '" + xoaBot + "'");
        saoLuu();
        ra("dropdb -U ojuser " + db + " && createdb -U ojuser -T goc " + db);

        KetQua kq = chay("");

        assertThat(kq.ma()).as(kq.ra()).isEqualTo(ma);
        assertThat(kq.ra()).containsPattern(dongPhaiThay);
    }

    private void themNguoi() {
        ra("psql -U ojuser -d " + db + """
                 -c "INSERT INTO users (handle, display_name) VALUES ('sau-sao-luu', 'x')"
                """);
    }

    /** Để sẵn một bản cũ đọc không ra: mọi ca không nêu tệp chỉ đạt khi script tự lấy bản MỚI NHẤT. */
    private String saoLuu() {
        ra("OJ_DB_NAME=" + db + " OJ_BACKUP_DIR=" + kho + " OJ_BACKUP_MIN_RATIO=0 /kiem/sao-luu-db.sh");
        ra("cd " + kho + "/gio && echo cu > oj-20260101-0000.dump && touch -d '2026-01-01 00:00' oj-20260101-0000.dump");
        return ra("ls -t " + kho + "/gio/oj-*.dump | head -1");
    }

    private KetQua khoiPhucThat(String tep) {
        return MaySaoLuu.goTrongTerminal(MAY, lenh("", "--that " + tep), db);
    }

    private KetQua chay(String thamSo) {
        return MaySaoLuu.chay(MAY, lenh("", thamSo));
    }

    private String lenh(String moiTruong, String thamSo) {
        return "OJ_DB_NAME=" + db + " OJ_BACKUP_DIR=" + kho + " " + moiTruong + " /kiem/khoi-phuc-db.sh " + thamSo;
    }

    private boolean coDb(String ten) {
        return ra("psql -U ojuser -d postgres -tAc 'SELECT datname FROM pg_database'").lines().anyMatch(ten::equals);
    }

    private String noiDung() {
        return MaySaoLuu.noiDung(MAY, db);
    }

    private static String ra(String lenh) {
        return MaySaoLuu.ra(MAY, lenh);
    }
}
