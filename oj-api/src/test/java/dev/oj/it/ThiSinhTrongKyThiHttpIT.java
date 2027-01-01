package dev.oj.it;

import dev.oj.contests.application.port.ContestAuthoringRepository;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.platform.security.Role;
import dev.oj.platform.settings.SystemSettings;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ThiSinhTrongKyThiHttpIT extends HttpIT {

    private static final String KY_THI = "/api/v1/contests";
    private static final String DE = "/api/v1/problems/A-PLUS-B";
    private static final String BAI_NOP = "/api/v1/submissions";
    private static final Duration MOT_GIO = Duration.ofHours(1);

    @Autowired ContestRepository contests;
    @Autowired ContestAuthoringRepository soanKyThi;

    private final Instant bayGio = Instant.now();
    private final Map<String, Object> bai = Map.of("problemId", PROBLEM_ID, "languageCode",
            "cpp20", "source", "int main(){}");

    private ResponseEntity<Map<String, Object>> gui(HttpMethod phuongThuc, String duongDan,
                                                    String token, Object than) {
        var spec = http.method(phuongThuc).uri(duongDan);
        if (token != null) {
            spec.header("Authorization", token);
        }
        return goi(than == null ? spec : spec.body(than));
    }

    private HttpStatus trangThai(HttpMethod phuongThuc, String duongDan, String token,
                                 Object than) {
        return HttpStatus.valueOf(gui(phuongThuc, duongDan, token, than).getStatusCode().value());
    }

    private long kyThi(Instant batDau, Instant ketThuc, long problemId) {
        long id = contests.tao(new ContestRepository.ContestMoi("thi-sinh-" + System.nanoTime(),
                "Thi thử", "ICPC", batDau, ketThuc, null, 20, true, true, SETTER_ID));
        soanKyThi.themDe(id, problemId, "A", 100, SETTER_ID, false);
        return id;
    }

    private long dangChay(long problemId) {
        return kyThi(bayGio.minus(MOT_GIO), bayGio.plus(MOT_GIO), problemId);
    }

    private List<Long> kyThiCuaCacBai() {
        return jdbc.sql("SELECT coalesce(contest_id, 0) FROM submissions ORDER BY id")
                .query(Long.class).list();
    }

    @Test
    @DisplayName("★ DK-08 · chủ kỳ thi, SETTER khác và ADMIN cũng đăng ký thi được như người dùng thường: 204, mỗi người một dòng đăng ký")
    void dk08_moi_vai_tro_deu_dang_ky_duoc() {
        long setterKhac = jdbc.sql("""
                INSERT INTO users (handle, email, display_name)
                VALUES ('setter-khac', 'setter-khac@oj.test', 'SETTER khác') RETURNING id
                """).query(Long.class).single();
        long id = kyThi(bayGio.plus(MOT_GIO), bayGio.plus(MOT_GIO.multipliedBy(4)), PROBLEM_ID);

        for (String token : List.of(bearer(SETTER_ID, "setter", Role.SETTER),
                bearer(setterKhac, "setter-khac", Role.SETTER),
                bearer(ADMIN_ID, "admin", Role.ADMIN))) {
            assertThat(trangThai(HttpMethod.POST, KY_THI + "/" + id + "/register", token, null))
                    .isEqualTo(HttpStatus.NO_CONTENT);
        }

        assertThat(jdbc.sql("SELECT user_id FROM contest_registrations WHERE contest_id = :c")
                .param("c", id).query(Long.class).list())
                .containsExactlyInAnyOrder(SETTER_ID, setterKhac, ADMIN_ID);
    }

    @Test
    @DisplayName("★ KG-19 · đề từng mở nay khoá lại vì một kỳ thi sắp tới: người từng nộp vẫn xem được bài nộp cũ của mình, nhưng không mở lại được đề")
    void kg19_bai_nop_cu_khi_de_khoa_lai() {
        var baiCu = gui(HttpMethod.POST, BAI_NOP, bearerDev(), bai);
        assertThat(baiCu.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

        kyThi(bayGio.plus(MOT_GIO), bayGio.plus(MOT_GIO.multipliedBy(4)), PROBLEM_ID);

        assertThat(trangThai(HttpMethod.GET, DE, bearerDev(), null))
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(trangThai(HttpMethod.GET, BAI_NOP + "/" + baiCu.getBody().get("submissionId"),
                bearerDev(), null)).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("★ NB-10 · ADMIN tắt nhận bài giữa giờ thi: nộp → 503 submission.maintenance, không ghi bài, đề vẫn xem được; bật lại là nộp được NGAY — lượt bị từ chối không tiêu mất 10 giây — và bài vẫn thuộc kỳ thi")
    void nb10_tat_nhan_bai_giua_gio_thi() {
        long id = dangChay(PROBLEM_ID);
        contests.dangKy(id, USER_ID, bayGio);

        congTac.dat(SystemSettings.NHAN_BAI_NOP, false, ADMIN_ID);
        var luotBiTuChoi = gui(HttpMethod.POST, BAI_NOP, bearerDev(), bai);
        assertThat(luotBiTuChoi.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(luotBiTuChoi.getBody()).containsEntry("code", "submission.maintenance");
        assertThat(trangThai(HttpMethod.GET, DE, bearerDev(), null)).isEqualTo(HttpStatus.OK);
        assertThat(kyThiCuaCacBai()).isEmpty();

        congTac.dat(SystemSettings.NHAN_BAI_NOP, true, ADMIN_ID);
        assertThat(trangThai(HttpMethod.POST, BAI_NOP, bearerDev(), bai))
                .isEqualTo(HttpStatus.ACCEPTED);
        assertThat(kyThiCuaCacBai()).containsExactly(id);
    }

    @Test
    @DisplayName("★ LT-11 · đề bật allow_public_solutions mà đang trong giờ thi: bài AC của thí sinh này vẫn 404 với thí sinh khác, và không lọt vào danh sách bài nộp của họ")
    void lt11_loi_giai_cong_khai_khong_mo_trong_gio_thi() {
        long de = jdbc.sql("""
                INSERT INTO problems (code, title, statement_md, statement_hash, time_limit_ms,
                                      memory_limit_kb, output_limit_kb, checker_type,
                                      scoring_mode, feedback_level, status, owner_id,
                                      published_at, current_testdata_version,
                                      allow_public_solutions)
                VALUES ('cho-xem-loi-giai', 'Đề cho xem lời giải', 'x', :hash, 1000, 262144,
                        65536, 'token', 'ALL_OR_NOTHING', 'TEST_INDEX', 'PUBLISHED', :owner,
                        now(), 1, TRUE)
                RETURNING id
                """).param("hash", "c".repeat(64)).param("owner", SETTER_ID)
                .query(Long.class).single();
        long thiSinhKhac = jdbc.sql("""
                INSERT INTO users (handle, email, display_name)
                VALUES ('thi-sinh-khac', 'thi-sinh-khac@oj.test', 'Thí sinh khác') RETURNING id
                """).query(Long.class).single();
        String tokenKhac = bearer(thiSinhKhac, "thi-sinh-khac", Role.USER);
        long id = dangChay(de);
        contests.dangKy(id, USER_ID, bayGio);
        contests.dangKy(id, thiSinhKhac, bayGio);
        jdbc.sql("""
                INSERT INTO source_blobs (sha256, content, byte_size)
                VALUES (:sha, 'int main(){}', 12) ON CONFLICT DO NOTHING
                """).param("sha", "a".repeat(64)).update();
        long baiAc = jdbc.sql("""
                INSERT INTO submissions (user_id, problem_id, contest_id, language_id,
                                         source_sha256, source_bytes, testdata_version, status,
                                         attempt, verdict, score, max_score, judged_at)
                VALUES (:u, :p, :c, 1, :sha, 12, 1, 'DONE', 1, 'AC', 100, 100, now())
                RETURNING id
                """).param("u", USER_ID).param("p", de).param("c", id).param("sha", "a".repeat(64))
                .query(Long.class).single();

        assertThat(trangThai(HttpMethod.GET, BAI_NOP + "/" + baiAc, tokenKhac, null))
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(gui(HttpMethod.GET, BAI_NOP + "?problemId=" + de, tokenKhac, null).getBody())
                .containsEntry("items", List.of());
        assertThat(trangThai(HttpMethod.GET, BAI_NOP + "/" + baiAc, bearerDev(), null))
                .as("đối chứng: chủ bài").isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("★ LT-14 · trọn một kỳ thi qua HTTP: tạo → gắn đề → đăng ký → chưa tới giờ thì khoá → tới giờ thì xem và nộp được, bài thuộc kỳ thi → hết giờ thì khách cũng xem được đề và bài nộp mới là bài luyện tập")
    void lt14_tron_mot_ky_thi() {
        String setter = bearer(SETTER_ID, "setter", Role.SETTER);
        Instant mai = bayGio.plus(Duration.ofDays(1));
        var tao = gui(HttpMethod.POST, KY_THI, setter, Map.of("slug", "tron-mot-ky-thi", "title",
                "Trọn một kỳ thi", "format", "ICPC", "startsAt", mai.toString(), "endsAt",
                mai.plus(MOT_GIO).toString()));
        assertThat(tao.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long id = ((Number) tao.getBody().get("contestId")).longValue();
        assertThat(trangThai(HttpMethod.POST, KY_THI + "/" + id + "/problems", setter,
                Map.of("problemId", PROBLEM_ID, "label", "A"))).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(trangThai(HttpMethod.POST, KY_THI + "/" + id + "/register", bearerDev(), null))
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(trangThai(HttpMethod.GET, DE, bearerDev(), null))
                .as("chưa tới giờ").isEqualTo(HttpStatus.NOT_FOUND);

        doiGio(id, bayGio.minus(MOT_GIO), bayGio.plus(MOT_GIO));
        assertThat(trangThai(HttpMethod.GET, DE, bearerDev(), null)).isEqualTo(HttpStatus.OK);
        assertThat(trangThai(HttpMethod.GET, DE, null, null))
                .as("khách, đang thi").isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(trangThai(HttpMethod.POST, BAI_NOP, bearerDev(), bai))
                .isEqualTo(HttpStatus.ACCEPTED);

        doiGio(id, bayGio.minus(MOT_GIO), bayGio.minusSeconds(1));
        assertThat(trangThai(HttpMethod.GET, DE, null, null))
                .as("khách, hết giờ").isEqualTo(HttpStatus.OK);
        quenLuotNopVuaRoi(USER_ID);
        assertThat(trangThai(HttpMethod.POST, BAI_NOP, bearerDev(), bai))
                .isEqualTo(HttpStatus.ACCEPTED);
        assertThat(kyThiCuaCacBai()).as("bài trong giờ thi, rồi bài luyện tập")
                .containsExactly(id, 0L);
    }

    private void doiGio(long contestId, Instant batDau, Instant ketThuc) {
        jdbc.sql("UPDATE contests SET starts_at = :tu, ends_at = :den WHERE id = :id")
                .param("tu", OffsetDateTime.ofInstant(batDau, ZoneOffset.UTC))
                .param("den", OffsetDateTime.ofInstant(ketThuc, ZoneOffset.UTC))
                .param("id", contestId).update();
    }
}
