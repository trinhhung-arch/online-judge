package dev.oj.it;

import dev.oj.contests.application.port.ContestAuthoringRepository;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.usecase.AuthorContestUseCase;
import dev.oj.contests.infrastructure.JdbcContestWindowQuery;
import dev.oj.contract.CheckerType;
import dev.oj.contract.ScoringMode;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import dev.oj.problems.application.usecase.AuthorProblemUseCase;
import dev.oj.problems.domain.FeedbackLevel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MotDeHaiKyThiIT extends PostgresIT {

    private static final Instant BAT_DAU = Instant.parse("2031-03-01T09:00:00Z");
    private static final Duration NAM_GIO = Duration.ofHours(5);
    private static final Instant KET_THUC = BAT_DAU.plus(NAM_GIO);
    private static final Duration MOT_GIO = Duration.ofHours(1);
    private static final Duration MOT_GIAY = Duration.ofSeconds(1);

    @Autowired ContestRepository contests;
    @Autowired ContestAuthoringRepository soanKyThi;
    @Autowired AuthorContestUseCase author;
    @Autowired AuthorProblemUseCase authorProblem;

    private long kyThi(Instant batDau, Instant ketThuc) {
        return kyThi(batDau, ketThuc, true);
    }

    private long kyThi(Instant batDau, Instant ketThuc, boolean batBuocDangKy) {
        return contests.tao(new ContestRepository.ContestMoi("hai-ky-" + System.nanoTime(),
                "Thi thử", "ICPC", batDau, ketThuc, null, 20, batBuocDangKy, true, SETTER_ID));
    }

    private long kyThiCoDe(Instant batDau, Instant ketThuc) {
        return kyThiCoDe(batDau, ketThuc, true);
    }

    private long kyThiCoDe(Instant batDau, Instant ketThuc, boolean batBuocDangKy) {
        long id = kyThi(batDau, ketThuc, batBuocDangKy);
        soanKyThi.themDe(id, PROBLEM_ID, "A", 100, SETTER_ID, false);
        return id;
    }

    private JdbcContestWindowQuery luc(Instant t) {
        return new JdbcContestWindowQuery(jdbc, Clock.fixed(t, ZoneOffset.UTC));
    }

    private long nguoi(String handle) {
        return jdbc.sql("""
                INSERT INTO users (handle, email, display_name) VALUES (:h, :email, :h)
                RETURNING id
                """).param("h", handle).param("email", handle + "@oj.test")
                .query(Long.class).single();
    }

    private boolean chongGio(Instant batDau, Instant ketThuc) {
        return soanKyThi.deNamTrongKyThiChongGio(kyThi(batDau, ketThuc), PROBLEM_ID,
                SETTER_ID, false);
    }

    @Test
    @DisplayName("★ AT-25 · bảng chồng giờ: trùng khít, bao ngoài, nằm trong, lấn một giây ở đầu hay cuối → chồng; chạm mép hai phía và cách xa → không")
    void at25_bang_chong_gio() {
        kyThiCoDe(BAT_DAU, KET_THUC);

        assertThat(chongGio(BAT_DAU, KET_THUC)).as("trùng khít").isTrue();
        assertThat(chongGio(BAT_DAU.minus(MOT_GIO), KET_THUC.plus(MOT_GIO))).as("bao ngoài").isTrue();
        assertThat(chongGio(BAT_DAU.plus(MOT_GIO), KET_THUC.minus(MOT_GIO))).as("nằm trong").isTrue();
        assertThat(chongGio(BAT_DAU.minus(MOT_GIO), BAT_DAU.plus(MOT_GIAY)))
                .as("lấn một giây ở đầu").isTrue();
        assertThat(chongGio(KET_THUC.minus(MOT_GIAY), KET_THUC.plus(MOT_GIO)))
                .as("lấn một giây ở cuối").isTrue();
        assertThat(chongGio(BAT_DAU.minus(MOT_GIO), BAT_DAU)).as("xong đúng lúc kia mở").isFalse();
        assertThat(chongGio(KET_THUC, KET_THUC.plus(MOT_GIO))).as("mở đúng lúc kia xong").isFalse();
        assertThat(chongGio(KET_THUC.plus(NAM_GIO), KET_THUC.plus(NAM_GIO).plus(MOT_GIO)))
                .as("cách xa").isFalse();
    }

    @Test
    @DisplayName("★ AT-26 · đổi nhãn đề trong chính kỳ thi của nó không bị coi là chồng giờ; gỡ đề ra rồi thì gắn được vào kỳ thi chồng giờ kia")
    void at26_doi_nhan_va_go_ra_gan_lai() {
        Instant mai = Instant.now().plus(Duration.ofDays(1));
        long a = kyThi(mai, mai.plus(NAM_GIO));
        long b = kyThi(mai.plus(MOT_GIO), mai.plus(NAM_GIO));

        try (var chu = GiaLapDanhTinh.dongVai(SETTER_ID, "setter", Role.SETTER)) {
            author.themDe(a, PROBLEM_ID, "A", 100);
            author.themDe(a, PROBLEM_ID, "C", 250);
            assertThat(contests.deCua(a)).singleElement().satisfies(de -> {
                assertThat(de.label()).isEqualTo("C");
                assertThat(de.points()).isEqualTo(250);
            });
            assertThatThrownBy(() -> author.themDe(b, PROBLEM_ID, "A", 100))
                    .hasFieldOrPropertyWithValue("code", "contest.de_trung_khung_gio");

            author.goDeKhoiKyThi(a, PROBLEM_ID);
            author.themDe(b, PROBLEM_ID, "A", 100);
            assertThat(chu).isNotNull();
        }

        assertThat(contests.deCua(a)).isEmpty();
        assertThat(contests.deCua(b)).hasSize(1);
    }

    @Test
    @DisplayName("★ KG-14 · đề thi xong lại được gắn vào kỳ thi sau: khoá lại cho tới giờ mở, kể cả với người từng thi nó; tới giờ chỉ mở cho người đăng ký kỳ sau; hết giờ thì mở cho mọi người")
    void kg14_de_thi_xong_lai_dung_o_ky_sau() {
        Instant kySau = KET_THUC.plus(Duration.ofDays(1));
        long truoc = kyThiCoDe(BAT_DAU, KET_THUC);
        long sau = kyThiCoDe(kySau, kySau.plus(NAM_GIO));
        long thiKySau = nguoi("thi-ky-sau");
        contests.dangKy(truoc, USER_ID, BAT_DAU.minus(MOT_GIO));
        contests.dangKy(sau, thiKySau, BAT_DAU.minus(MOT_GIO));

        for (Long ai : Arrays.asList(null, USER_ID, thiKySau)) {
            assertThat(luc(KET_THUC.plus(MOT_GIO)).deBiKhoaBoiLichThi(PROBLEM_ID, ai, false))
                    .as("người %s, giữa hai kỳ thi", ai).isTrue();
            assertThat(luc(kySau.plus(NAM_GIO)).deBiKhoaBoiLichThi(PROBLEM_ID, ai, false))
                    .as("người %s, xong cả hai kỳ thi", ai).isFalse();
        }
        assertThat(luc(kySau).deBiKhoaBoiLichThi(PROBLEM_ID, USER_ID, false))
                .as("chỉ đăng ký kỳ trước").isTrue();
        assertThat(luc(kySau).deBiKhoaBoiLichThi(PROBLEM_ID, thiKySau, false)).isFalse();
    }

    @Test
    @DisplayName("★ NB-08 · đề dùng ở hai kỳ thi nối đuôi: trước mốc nối bài thuộc kỳ đầu, từ đúng mốc nối thuộc kỳ sau; ngoài cả hai thì là bài luyện tập")
    void nb08_bai_nop_thuoc_dung_mot_ky_thi() {
        long dau = kyThiCoDe(BAT_DAU, KET_THUC);
        long noiDuoi = kyThiCoDe(KET_THUC, KET_THUC.plus(NAM_GIO));

        assertThat(luc(BAT_DAU.minus(MOT_GIAY)).contestDangChayChuaDe(PROBLEM_ID)).isEmpty();
        assertThat(luc(KET_THUC.minus(MOT_GIAY)).contestDangChayChuaDe(PROBLEM_ID)).hasValue(dau);
        assertThat(luc(KET_THUC).contestDangChayChuaDe(PROBLEM_ID)).hasValue(noiDuoi);
        assertThat(luc(KET_THUC.plus(NAM_GIO)).contestDangChayChuaDe(PROBLEM_ID)).isEmpty();
    }

    @Test
    @DisplayName("★ KG-15 · trang đề và danh sách đề luôn trả lời giống nhau: khách, người đăng ký, người chưa đăng ký × bắt buộc hay không bắt buộc đăng ký × năm mốc giờ")
    void kg15_trang_de_va_danh_sach_de_khop_nhau() {
        long chuaDangKy = nguoi("chua-dang-ky");
        for (boolean batBuoc : new boolean[]{true, false}) {
            jdbc.sql("DELETE FROM contests").update();
            long id = kyThiCoDe(BAT_DAU, KET_THUC, batBuoc);
            contests.dangKy(id, USER_ID, BAT_DAU.minus(MOT_GIO));

            for (Instant t : List.of(BAT_DAU.minus(MOT_GIAY), BAT_DAU, BAT_DAU.plus(MOT_GIO),
                    KET_THUC.minus(MOT_GIAY), KET_THUC)) {
                for (Long ai : Arrays.asList(null, USER_ID, chuaDangKy)) {
                    boolean moCua = !t.isBefore(KET_THUC)
                            || !t.isBefore(BAT_DAU) && (!batBuoc || Long.valueOf(USER_ID).equals(ai));
                    String ca = "người %s, bắt buộc đăng ký %s, lúc %s".formatted(ai, batBuoc, t);
                    assertThat(luc(t).deBiKhoaBoiLichThi(PROBLEM_ID, ai, false))
                            .as("trang đề: %s", ca).isEqualTo(!moCua);
                    assertThat(luc(t).deBiKhoaChoNguoiXem(ai).contains(PROBLEM_ID))
                            .as("danh sách đề: %s", ca).isEqualTo(!moCua);
                }
            }
        }
    }

    @Test
    @DisplayName("★ LT-09 · chấm lại bị khoá theo từng giây của kỳ thi, kể cả kỳ thi chưa có đề nào: mở tới starts_at − 1s, khoá từ starts_at tới ends_at − 1s, mở lại đúng ends_at")
    void lt09_co_ky_thi_dang_chay_theo_tung_giay() {
        kyThi(BAT_DAU, KET_THUC);

        assertThat(luc(BAT_DAU.minus(MOT_GIAY)).coKyThiDangChay()).isFalse();
        assertThat(luc(BAT_DAU).coKyThiDangChay()).isTrue();
        assertThat(luc(KET_THUC.minus(MOT_GIAY)).coKyThiDangChay()).isTrue();
        assertThat(luc(KET_THUC).coKyThiDangChay()).isFalse();
    }

    @Test
    @DisplayName("★ LT-10 · kỳ thi đã kết thúc và bảng đã chốt thì chủ đề sửa lại được đề; đề còn nằm trong một kỳ thi khác đang chạy thì vẫn 409 problem.dang_trong_ky_thi")
    void lt10_sua_de_sau_ky_thi() {
        Instant bayGio = Instant.now();
        long daXong = kyThiCoDe(bayGio.minus(NAM_GIO), bayGio.minus(MOT_GIAY));
        jdbc.sql("UPDATE contests SET standings_settled_at = now() WHERE id = :id")
                .param("id", daXong).update();

        try (var chu = GiaLapDanhTinh.dongVai(SETTER_ID, "setter", Role.SETTER)) {
            authorProblem.sua(PROBLEM_ID, suaDe());
            kyThiCoDe(bayGio.minus(MOT_GIAY), bayGio.plus(NAM_GIO));
            assertThatThrownBy(() -> authorProblem.sua(PROBLEM_ID, suaDe()))
                    .hasFieldOrPropertyWithValue("code", "problem.dang_trong_ky_thi");
            assertThat(chu).isNotNull();
        }
    }

    private AuthorProblemUseCase.Command suaDe() {
        return jdbc.sql("""
                SELECT code, title, statement_md, time_limit_ms, memory_limit_kb
                  FROM problems WHERE id = :id
                """).param("id", PROBLEM_ID)
                .query((rs, i) -> new AuthorProblemUseCase.Command(rs.getString("code"),
                        rs.getString("title"), rs.getString("statement_md"),
                        rs.getInt("time_limit_ms"), rs.getInt("memory_limit_kb"),
                        CheckerType.TOKEN, null, ScoringMode.ALL_OR_NOTHING,
                        FeedbackLevel.TEST_INDEX, false)).single();
    }
}
