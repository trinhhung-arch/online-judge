package dev.oj.it;

import dev.oj.contests.api.ContestResponses;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.StandingsReader;
import dev.oj.contests.application.port.StandingsReader.DongCoHang;
import dev.oj.contests.application.usecase.GetStandingsUseCase;
import dev.oj.contests.domain.DoiChungTinhDiem;
import dev.oj.contests.domain.DoiChungTinhDiem.KetQua;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

class BangXepHangDocIT extends PostgresIT {

    private static final KetQua CHUA_CO_GI = new KetQua(0, 0, 0, null);

    @Autowired ApplicationContext ctx;
    @Autowired JdbcStandingsReader bang;
    @Autowired StandingsUpdater updater;
    @Autowired GetStandingsUseCase getStandings;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private final Instant batDau = bayGio.minus(Duration.ofHours(2));
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    private long kyThi(Instant dongBang) {
        return du.kyThi("ICPC", batDau, bayGio.plus(Duration.ofHours(1)), dongBang, true);
    }

    private ContestResponses.BangXepHang xem(long contestId, long userId, Role role) {
        return ContestResponses.BangXepHang.tu(
                getStandings.thucHien(contestId, new CurrentUser(userId, "x", role)));
    }

    @ParameterizedTest(name = "hạt giống {0}")
    @ValueSource(longs = {1, 2, 3})
    @DisplayName("★ BX-22 · 40 người với rất nhiều cặp bằng điểm: top, hạng, vùng quanh mình và hạng trên API đều khớp cách xếp viết lại từ đặc tả — ở bảng thật lẫn bảng đóng băng")
    void bx22_xep_hang_khop_dac_ta(long hat) {
        long id = kyThi(bayGio.minus(Duration.ofMinutes(20)));
        Map<Long, KetQua> that = new TreeMap<>();
        Map<Long, KetQua> chup = new TreeMap<>();
        Random r = new Random(hat);
        du.trongMotGiaoDich(() -> du.nhieuNguoi(40).forEach(u -> {
            that.put(u, ghi(id, u, ketQuaNgauNhien(r), false));
            chup.put(u, r.nextInt(4) == 0 ? CHUA_CO_GI
                    : ghi(id, u, ketQuaNgauNhien(r), true));
        }));

        khopDacTa(id, that, false);
        khopDacTa(id, chup, true);
    }

    private void khopDacTa(long id, Map<Long, KetQua> dacTa, boolean dongBang) {
        List<KetQua> theoThuTu = dacTa.values().stream().sorted(DoiChungTinhDiem.THU_TU).toList();
        assertThat(bang.top(id, 50, dongBang)).extracting(BangXepHangDocIT::ketQua)
                .containsExactlyElementsOf(theoThuTu);
        assertThat(bang.top(id, 7, dongBang)).extracting(BangXepHangDocIT::ketQua)
                .containsExactlyElementsOf(theoThuTu.subList(0, 7));
        assertThat(xem(id, ADMIN_ID, dongBang ? Role.USER : Role.ADMIN).top())
                .hasSize(dacTa.size()).allSatisfy(d -> assertThat(d.hang())
                        .isEqualTo(DoiChungTinhDiem.hang(dacTa, d.userId())));

        for (long u : dacTa.keySet()) {
            int hang = DoiChungTinhDiem.hang(dacTa, u);
            List<DongCoHang> quanh = bang.quanhNguoi(id, u, 2, dongBang);

            assertThat(bang.hang(id, u, dongBang)).hasValue(hang);
            assertThat(quanh).hasSizeBetween(3, 5).isSortedAccordingTo(
                    java.util.Comparator.comparingInt(DongCoHang::hang));
            assertThat(quanh).filteredOn(d -> d.dong().userId() == u).singleElement()
                    .extracting(DongCoHang::hang).isEqualTo(hang);
            assertThat(quanh).allSatisfy(d -> assertThat(d.hang())
                    .isEqualTo(DoiChungTinhDiem.hang(dacTa, d.dong().userId())));
        }
    }

    @Test
    @DisplayName("★ BX-23 · vùng quanh mình ở hai đầu bảng: người đầu chỉ có phía dưới, người cuối chỉ có phía trên, một mình một bảng thì chỉ có mình")
    void bx23_vung_quanh_o_hai_dau_bang() {
        long id = kyThi(null);
        List<Long> cac = du.nhieuNguoi(5);
        for (int i = 0; i < 5; i++) {
            du.nop(id, cac.get(i), PROBLEM_ID, "AC", 100, batDau.plus(Duration.ofMinutes(i + 1)));
        }
        updater.capNhat(du.doc(id));
        long motMinh = kyThi(null);
        du.nop(motMinh, cac.get(0), PROBLEM_ID, "AC", 100, batDau);
        updater.capNhat(du.doc(motMinh));

        assertThat(hangQuanh(id, cac.get(0))).containsExactly(1, 2, 3);
        assertThat(hangQuanh(id, cac.get(1))).containsExactly(1, 2, 3, 4);
        assertThat(hangQuanh(id, cac.get(4))).containsExactly(3, 4, 5);
        assertThat(hangQuanh(motMinh, cac.get(0))).containsExactly(1);
        assertThat(hangQuanh(motMinh, cac.get(1))).as("không có trên bảng này").isEmpty();
        assertThat(xem(motMinh, cac.get(1), Role.USER)).satisfies(b -> {
            assertThat(b.cuaToi()).isNull();
            assertThat(b.hangCuaToi()).isNull();
        });
    }

    @Test
    @DisplayName("BX-24 · người có nộp mà chưa đạt đề nào: 0 điểm, 0 phạt, đứng sau mọi người có điểm và đồng hạng với nhau")
    void bx24_chua_dat_de_nao() {
        long id = kyThi(null);
        List<Long> cac = du.nhieuNguoi(4);
        du.nop(id, cac.get(0), PROBLEM_ID, "WA", 0, batDau.plusSeconds(60));
        du.nop(id, cac.get(1), PROBLEM_ID, "CE", 0, batDau.plusSeconds(120));
        du.nop(id, cac.get(2), PROBLEM_ID, "AC", 100, batDau.plusSeconds(7000));
        du.nop(id, cac.get(3), PROBLEM_ID, "IE", 0, batDau.plusSeconds(180));
        updater.capNhat(du.doc(id));

        var top = xem(id, ADMIN_ID, Role.ADMIN).top();
        assertThat(top).extracting(ContestResponses.Dong::hang).containsExactly(1, 2, 2, 2);
        assertThat(top.get(0).userId()).isEqualTo(cac.get(2));
        assertThat(top.subList(1, 4)).allSatisfy(d -> {
            assertThat(d.tongDiem()).isZero();
            assertThat(d.penaltyGiay()).as("lần sai ở đề chưa đạt không bị phạt").isZero();
        });
    }

    @Test
    @DisplayName("★ BX-25 · một lượt xem bảng tốn số câu SQL như nhau dù có 3 hay 60 người")
    void bx25_so_cau_sql_khong_theo_so_nguoi() {
        long it = kyThi(null);
        long nhieu = kyThi(null);
        List<Long> cac = du.nhieuNguoi(60);
        du.trongMotGiaoDich(() -> {
            cac.subList(0, 3).forEach(u -> ghi(it, u, new KetQua(1, 60, 1, batDau), false));
            cac.forEach(u -> ghi(nhieu, u, new KetQua(1, 60, 1, batDau), false));
        });

        assertThat(soCauSql(nhieu, cac.get(0))).isEqualTo(soCauSql(it, cac.get(0))).isPositive();
    }

    @Test
    @DisplayName("★ BX-26 · đúng 50 người thì top đủ 50; người thứ 51 không có trong top nhưng vẫn thấy dòng của mình và hai người ngay trên")
    void bx26_bien_50_51() {
        long id = kyThi(null);
        List<Long> cac = du.nhieuNguoi(51);
        du.trongMotGiaoDich(() -> {
            for (int i = 0; i < 50; i++) {
                ghi(id, cac.get(i), new KetQua(1, 60 * i, 1, batDau.plusSeconds(60 * i)), false);
            }
        });
        assertThat(xem(id, cac.get(0), Role.USER).top()).hasSize(50);

        ghi(id, cac.get(50), new KetQua(0, 0, 0, null), false);

        var cuaNguoiCuoi = xem(id, cac.get(50), Role.ADMIN);
        assertThat(cuaNguoiCuoi.top()).hasSize(50).extracting(ContestResponses.Dong::userId)
                .doesNotContain(cac.get(50));
        assertThat(cuaNguoiCuoi.hangCuaToi()).isEqualTo(51);
        assertThat(cuaNguoiCuoi.quanhToi()).extracting(ContestResponses.Dong::hang)
                .containsExactly(49, 50, 51);
    }

    @Test
    @DisplayName("★ BX-28 · bài luyện tập (không gắn kỳ thi) của cùng người, cùng đề, cùng lúc: không vào bảng")
    void bx28_bai_luyen_tap_khong_vao_bang() {
        long id = kyThi(null);
        long a = du.nguoi("nguoi-a");
        du.nop(id, a, PROBLEM_ID, "WA", 0, batDau.plusSeconds(60));
        du.nop(null, a, PROBLEM_ID, "AC", 100, batDau.plusSeconds(120));
        du.nop(null, du.nguoi("chi-luyen-tap"), PROBLEM_ID, "AC", 100, batDau.plusSeconds(120));

        assertThat(updater.capNhat(du.doc(id))).isEqualTo(1);

        assertThat(bang.top(id, 50, false)).singleElement().satisfies(d -> {
            assertThat(d.userId()).isEqualTo(a);
            assertThat(d.soBaiDat()).isZero();
        });
    }

    @Test
    @DisplayName("BX-36 · tài khoản bị khoá giữa kỳ thi: dòng, điểm và handle giữ nguyên (FR-AUTH-07: dữ liệu bài nộp giữ nguyên)")
    void bx36_tai_khoan_bi_khoa() {
        long id = kyThi(null);
        long a = du.nguoi("bi-khoa");
        du.nop(id, a, PROBLEM_ID, "AC", 100, batDau.plusSeconds(60));
        updater.capNhat(du.doc(id));
        List<StandingsReader.Dong> truoc = bang.top(id, 50, false);

        jdbc.sql("UPDATE users SET status = 'DISABLED' WHERE id = :u").param("u", a).update();

        assertThat(bang.top(id, 50, false)).isEqualTo(truoc);
    }

    private List<Integer> hangQuanh(long contestId, long userId) {
        return bang.quanhNguoi(contestId, userId, 2, false).stream().map(DongCoHang::hang).toList();
    }

    @Test
    @DisplayName("★ DB-30 · cột Chờ không đếm bài đã bị ẩn, ở cả top, dòng của tôi và vùng quanh mình — bài ẩn không bao giờ được tính điểm")
    void db30_cot_cho_khong_dem_bai_an() {
        long id = kyThi(bayGio.minus(Duration.ofMinutes(20)));
        long a = du.nguoi("nguoi-a");
        du.nop(id, a, PROBLEM_ID, "WA", 0, bayGio.minus(Duration.ofMinutes(60)));
        long bai = du.nop(id, a, PROBLEM_ID, "AC", 100, bayGio.minus(Duration.ofMinutes(10)));
        updater.capNhat(du.doc(id));
        du.nhipDongBang(500, bayGio).nhip();
        assertThat(cotCho(id, a)).containsExactly(1, 1, 1);

        du.anHien(bai, true);

        assertThat(cotCho(id, a)).containsExactly(0, 0, 0);
    }

    private List<Integer> cotCho(long contestId, long userId) {
        return List.of(bang.top(contestId, 50, true).getFirst().soBaiChoSauFreeze(),
                bang.cuaNguoi(contestId, userId, true).orElseThrow().soBaiChoSauFreeze(),
                bang.quanhNguoi(contestId, userId, 2, true).getFirst().dong().soBaiChoSauFreeze());
    }

    private int soCauSql(long contestId, long userId) {
        DemQuery.batDau();
        try {
            getStandings.thucHien(contestId, new CurrentUser(userId, "x", Role.USER));
            return DemQuery.dem();
        } finally {
            DemQuery.dungDem();
        }
    }

    private KetQua ketQuaNgauNhien(Random r) {
        int dat = r.nextInt(3);
        return dat == 0 ? CHUA_CO_GI : new KetQua(dat, 60 * r.nextInt(3), dat,
                batDau.plusSeconds(r.nextInt(3)));
    }

    private KetQua ghi(long contestId, long userId, KetQua k, boolean dongBang) {
        String sql = dongBang ? """
                INSERT INTO contest_standings_frozen (contest_id, user_id, total_score,
                                               penalty_seconds, solved_count, last_scoring_at)
                VALUES (:c, :u, :diem, :phat, :dat, :cuoi)
                """ : """
                INSERT INTO contest_standings (contest_id, user_id, total_score,
                                               penalty_seconds, solved_count, last_scoring_at)
                VALUES (:c, :u, :diem, :phat, :dat, :cuoi)
                """;
        jdbc.sql(sql).param("c", contestId).param("u", userId).param("diem", k.tongDiem())
                .param("phat", k.penaltyGiay()).param("dat", k.soBaiDat())
                .param("cuoi", k.lanGhiDiemCuoi() == null ? null
                        : DuLieuBang.gio(k.lanGhiDiemCuoi())).update();
        return k;
    }

    private static KetQua ketQua(StandingsReader.Dong d) {
        return new KetQua(d.tongDiem(), d.penaltyGiay(), d.soBaiDat(), d.lanGhiDiemCuoi());
    }
}
