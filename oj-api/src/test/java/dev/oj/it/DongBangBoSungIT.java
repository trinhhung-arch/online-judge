package dev.oj.it;

import dev.oj.contests.api.ContestResponses;
import dev.oj.contests.application.RebuildStandingsJob;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.StandingsReader.Dong;
import dev.oj.contests.application.usecase.GetStandingsUseCase;
import dev.oj.contests.application.usecase.RevealStandingsUseCase;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class DongBangBoSungIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired JdbcStandingsReader bang;
    @Autowired StandingsUpdater updater;
    @Autowired GetStandingsUseCase getStandings;
    @Autowired RevealStandingsUseCase reveal;
    @Autowired RebuildStandingsJob rebuild;
    @Autowired ObjectMapper json;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private final Instant batDau = bayGio.minus(Duration.ofHours(3));
    private final Instant dongBang = bayGio.minus(Duration.ofMinutes(60));
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    @AfterEach
    void huyDiemHen() {
        DiemHenSql.huyHet();
    }

    private long dangThi(String theThuc) {
        return du.kyThi(theThuc, batDau, bayGio.plus(Duration.ofHours(1)), dongBang, true);
    }

    private long vuaKetThuc(Instant dongBangLuc) {
        return du.kyThi("ICPC", batDau, bayGio.minus(Duration.ofMinutes(10)), dongBangLuc, true);
    }

    private void capNhatVaChup(long id) {
        updater.capNhat(du.doc(id));
        du.nhipDongBang(500, bayGio).nhip();
    }

    private Dong chup(long id, long userId) {
        return bang.cuaNguoi(id, userId, true).orElseThrow();
    }

    private void congBo(long id) {
        try (var admin = GiaLapDanhTinh.dongVai(ADMIN_ID, "admin", Role.ADMIN)) {
            reveal.thucHien(id);
        }
    }

    private long soLanAuditCongBo(long id) {
        return jdbc.sql("""
                SELECT count(*) FROM audit_log
                 WHERE action = 'CONTEST_STANDINGS_REVEALED' AND entity_id = :c
                """).param("c", id).query(Long.class).single();
    }

    @Test
    @DisplayName("★ DB-18 · biên freeze_at tới từng micro giây: nộp trước 1 µs thì vào bản chụp, đúng freeze_at thì chỉ vào cột Chờ")
    void db18_bien_gio_dong_bang() {
        long id = dangThi("ICPC");
        long kip = du.nguoi("kip-gio");
        long tre = du.nguoi("dung-gio-dong-bang");
        du.nop(id, kip, PROBLEM_ID, "AC", 100, dongBang.minus(1, ChronoUnit.MICROS));
        du.nop(id, tre, PROBLEM_ID, "AC", 100, dongBang);

        capNhatVaChup(id);

        assertThat(chup(id, kip)).extracting(Dong::soBaiDat, Dong::soBaiChoSauFreeze)
                .containsExactly(1, 0);
        assertThat(chup(id, tre)).extracting(Dong::soBaiDat, Dong::soBaiChoSauFreeze)
                .containsExactly(0, 1);
    }

    @Test
    @DisplayName("★ DB-19 · IOI: bản chụp quy đổi theo points của đề và giữ lần cao nhất TRƯỚC giờ đóng băng")
    void db19_ban_chup_ioi() {
        long id = dangThi("IOI");
        du.gan(id, PROBLEM_ID, "A", 250);
        long a = du.nguoi("nguoi-a");
        du.nop(id, a, PROBLEM_ID, "WA", 40, dongBang.minusSeconds(600));
        du.nop(id, a, PROBLEM_ID, "WA", 20, dongBang.minusSeconds(300));
        du.nop(id, a, PROBLEM_ID, "AC", 100, dongBang.plusSeconds(60));

        capNhatVaChup(id);

        assertThat(chup(id, a).tongDiem()).isEqualTo(100);
        assertThat(bang.cuaNguoi(id, a, false).orElseThrow().tongDiem()).isEqualTo(250);
    }

    @Test
    @DisplayName("★ DB-21 · không ai nộp sau giờ đóng băng: bản chụp trùng bảng thật từng dòng một")
    void db21_ban_chup_trung_bang_that() {
        long id = dangThi("ICPC");
        List<Long> cac = du.nhieuNguoi(4);
        du.nop(id, cac.get(0), PROBLEM_ID, "WA", 0, batDau.plusSeconds(60));
        du.nop(id, cac.get(0), PROBLEM_ID, "AC", 100, batDau.plusSeconds(600));
        du.nop(id, cac.get(1), PROBLEM_ID, "AC", 100, batDau.plusSeconds(900));
        du.nop(id, cac.get(2), PROBLEM_ID, "TLE", 0, batDau.plusSeconds(960));
        du.nop(id, cac.get(3), PROBLEM_ID, "AC", 100, batDau.plusSeconds(30));

        capNhatVaChup(id);

        assertThat(bang.top(id, 50, true)).hasSize(4).isEqualTo(bang.top(id, 50, false));
    }

    @Test
    @DisplayName("★ DB-22 · hai máy cùng tới nhịp chụp: máy sau đứng chờ khoá rồi thấy đã chụp, không chụp đè")
    void db22_hai_may_cung_chup() throws InterruptedException {
        long id = dangThi("ICPC");
        long a = du.nguoi("nguoi-a");
        du.nop(id, a, PROBLEM_ID, "AC", 100, dongBang.minusSeconds(60));
        CountDownLatch mayMotSapGhiDau = new CountDownLatch(1);
        Thread mayMot = new Thread(() -> du.nhipDongBang(500, bayGio).nhip());
        Thread mayHai = new Thread(() -> du.nhipDongBang(500, bayGio.plusSeconds(5)).nhip());
        DiemHenSql.hen(mayMot, "SET frozen_captured_at", mayMotSapGhiDau, du::coLuotChoKhoa);

        mayMot.start();
        assertThat(mayMotSapGhiDau.await(10, TimeUnit.SECONDS)).isTrue();
        mayHai.start();
        mayMot.join(20_000);
        mayHai.join(20_000);

        assertThat(jdbc.sql("SELECT frozen_captured_at = :luc FROM contests WHERE id = :c")
                .param("luc", DuLieuBang.gio(bayGio)).param("c", id).query(Boolean.class).single())
                .as("dấu đã chụp vẫn là của máy một").isTrue();
        assertThat(chup(id, a).soBaiDat()).isEqualTo(1);
    }

    @Test
    @DisplayName("★ DB-24 · đang đóng băng: bài sau giờ đóng băng là AC hay WA thì JSON mà khách, chính chủ và SETTER nhận được giống nhau từng chữ — không suy ra được verdict")
    void db24_khong_suy_ra_duoc_verdict() {
        long id = dangThi("ICPC");
        long a = du.nguoi("nguoi-a");
        du.nop(id, a, PROBLEM_ID, "WA", 0, dongBang.minusSeconds(600));
        long sau = du.nop(id, a, PROBLEM_ID, "WA", 0, dongBang.plusSeconds(60));
        capNhatVaChup(id);
        List<CurrentUser> khongPhaiAdmin = Arrays.asList(null,
                new CurrentUser(a, "nguoi-a", Role.USER),
                new CurrentUser(SETTER_ID, "setter", Role.SETTER));
        List<String> khiWa = khongPhaiAdmin.stream().map(u -> xemJson(id, u)).toList();
        String adminKhiWa = xemJson(id, new CurrentUser(ADMIN_ID, "admin", Role.ADMIN));

        du.cham(sau, "AC", 100);
        updater.xoaTrang(id);
        updater.capNhat(du.doc(id));

        assertThat(khongPhaiAdmin.stream().map(u -> xemJson(id, u)).toList()).isEqualTo(khiWa);
        assertThat(xemJson(id, new CurrentUser(ADMIN_ID, "admin", Role.ADMIN)))
                .as("đối chứng: ADMIN thì thấy khác").isNotEqualTo(adminKhiWa);
    }

    private String xemJson(long id, CurrentUser nguoi) {
        return json.writeValueAsString(
                ContestResponses.BangXepHang.tu(getStandings.thucHien(id, nguoi)));
    }

    @Test
    @DisplayName("DB-25 · công bố kỳ thi không đặt đóng băng: không lỗi, bảng vẫn y như cũ")
    void db25_cong_bo_khi_khong_dong_bang() {
        long id = vuaKetThuc(null);
        du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, batDau.plusSeconds(60));
        updater.capNhat(du.doc(id));
        List<Dong> truoc = getStandings.thucHien(id).top();

        congBo(id);

        assertThat(truoc).hasSize(1);
        assertThat(getStandings.thucHien(id).top()).isEqualTo(truoc);
        assertThat(getStandings.thucHien(id).dongBang()).isFalse();
    }

    @Test
    @DisplayName("★ DB-26 · dựng lại bảng khi chưa công bố: bảng thật đổi, bản chụp công khai không đổi")
    void db26_dung_lai_khong_dung_ban_chup() {
        long id = vuaKetThuc(dongBang);
        long a = du.nguoi("nguoi-a");
        du.nop(id, a, PROBLEM_ID, "WA", 0, dongBang.minusSeconds(600));
        long sau = du.nop(id, a, PROBLEM_ID, "WA", 0, dongBang.plusSeconds(60));
        capNhatVaChup(id);
        List<Dong> chupTruoc = bang.top(id, 50, true);

        du.cham(sau, "AC", 100);
        rebuild.chay(new JobContextGia(Map.of("contestId", id), ADMIN_ID));

        assertThat(bang.cuaNguoi(id, a, false).orElseThrow().soBaiDat()).isEqualTo(1);
        assertThat(bang.top(id, 50, true)).isEqualTo(chupTruoc);
    }

    @Test
    @DisplayName("★ DB-27 · ADMIN công bố tay trước khi bảng chốt: nhịp chốt không công bố lần hai, không thêm audit, giờ công bố giữ nguyên")
    void db27_cong_bo_tay_roi_moi_chot() {
        long id = vuaKetThuc(dongBang);
        congBo(id);
        Instant luc = du.doc(id).unfrozenAt();

        updater.nhip();

        assertThat(du.doc(id).unfrozenAt()).isEqualTo(luc);
        assertThat(soLanAuditCongBo(id)).isEqualTo(1);
        assertThat(jdbc.sql("SELECT standings_settled_at IS NOT NULL FROM contests WHERE id = :c")
                .param("c", id).query(Boolean.class).single()).isTrue();
    }

    @Test
    @DisplayName("DB-28 · bật tự công bố nhưng không đặt đóng băng: chỉ chốt, không ghi giờ công bố, không audit")
    void db28_khong_dong_bang_thi_khong_cong_bo() {
        long id = vuaKetThuc(null);

        updater.nhip();

        assertThat(du.doc(id).unfrozenAt()).isNull();
        assertThat(soLanAuditCongBo(id)).isZero();
    }

    @Test
    @DisplayName("DB-29 · nộp trước giờ đóng băng nhưng chấm xong SAU lúc chụp: chưa thấy ở bản chụp lẫn cột Chờ, có ở bảng thật, hiện ra khi công bố (hệ quả đã nhận ở ADR 022)")
    void db29_cham_xong_sau_luc_chup() {
        long id = vuaKetThuc(dongBang);
        long a = du.nguoi("nguoi-a");
        long cho = du.nopCho(id, a, PROBLEM_ID, dongBang.minusSeconds(30));
        capNhatVaChup(id);

        du.cham(cho, "AC", 100);
        updater.capNhat(du.doc(id));

        assertThat(chup(id, a)).extracting(Dong::soBaiDat, Dong::soBaiChoSauFreeze)
                .containsExactly(0, 0);
        congBo(id);
        assertThat(getStandings.thucHien(id).top()).singleElement()
                .extracting(Dong::soBaiDat).isEqualTo(1);
    }

    @Test
    @DisplayName("★ DB-31 · người chỉ nộp sau giờ đóng băng: có hạng và có vùng quanh mình trên bản chụp, đứng dưới người đã có điểm")
    void db31_nguoi_chi_nop_sau_dong_bang() {
        long id = dangThi("ICPC");
        long truoc = du.nguoi("co-diem");
        long sau = du.nguoi("chi-nop-sau");
        du.nop(id, truoc, PROBLEM_ID, "AC", 100, dongBang.minusSeconds(60));
        du.nop(id, sau, PROBLEM_ID, "AC", 100, dongBang.plusSeconds(60));
        capNhatVaChup(id);

        assertThat(bang.hang(id, sau, true)).hasValue(2);
        assertThat(bang.quanhNguoi(id, sau, 2, true))
                .extracting(d -> d.dong().userId() + " hạng " + d.hang())
                .containsExactly(truoc + " hạng 1", sau + " hạng 2");
    }

    @Test
    @DisplayName("DB-32 · freeze_at đúng bằng ends_at: mọi bài trong giờ thi vào bản chụp, nhưng bảng vẫn đóng cho tới khi công bố")
    void db32_dong_bang_dung_gio_ket_thuc() {
        Instant ketThuc = bayGio.minus(Duration.ofMinutes(10));
        long id = vuaKetThuc(ketThuc);
        du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, ketThuc.minusSeconds(1));
        capNhatVaChup(id);

        assertThat(getStandings.thucHien(id)).satisfies(b -> {
            assertThat(b.dongBang()).isTrue();
            assertThat(b.top()).singleElement().extracting(Dong::soBaiDat).isEqualTo(1);
        });
        congBo(id);
        assertThat(getStandings.thucHien(id).dongBang()).isFalse();
    }
}
