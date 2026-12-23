package dev.oj.it;

import dev.oj.contests.application.FreezeStandingsScheduler;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.StandingsReader;
import dev.oj.contests.application.port.StandingsReader.Dong;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import dev.oj.judging.domain.JudgingException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BaiAnBoSungIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired JdbcStandingsReader bang;
    @Autowired StandingsReader bangQuaCache;
    @Autowired StandingsUpdater updater;
    @Autowired FreezeStandingsScheduler freeze;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private final Instant batDau = bayGio.minus(Duration.ofHours(3));
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    @AfterEach
    void huyDiemHen() {
        DiemHenSql.huyHet();
    }

    private long dangThi(String theThuc, Instant dongBang) {
        return du.kyThi(theThuc, batDau, bayGio.plus(Duration.ofHours(1)), dongBang, true);
    }

    private Instant phut(int thu) {
        return batDau.plus(Duration.ofMinutes(thu));
    }

    private Dong dong(long id, long userId) {
        return bang.cuaNguoi(id, userId, false).orElseThrow();
    }

    @Test
    @DisplayName("★ BA-04 · bài bị ẩn khi còn chờ chấm vẫn giữ chỗ như mọi bài: chấm xong thì bài phía sau vào ngay, bài ẩn không được cộng")
    void ba04_bai_cho_bi_an_van_giu_cho() {
        long id = dangThi("ICPC", null);
        long b = du.nguoi("nop-sau");
        long cho = du.nopCho(id, du.nguoi("bi-an"), PROBLEM_ID, phut(1));
        du.nop(id, b, PROBLEM_ID, "AC", 100, phut(2));
        assertThat(updater.capNhat(du.doc(id))).as("đối chứng: chưa ẩn thì bảng đứng chờ").isZero();

        du.anHien(cho, true);
        assertThat(updater.capNhat(du.doc(id))).isZero();

        du.cham(cho, "AC", 100);

        assertThat(updater.capNhat(du.doc(id))).isEqualTo(1);
        assertThat(bang.top(id, 50, false)).extracting(Dong::userId).containsExactly(b);
    }

    @Test
    @DisplayName("★ BA-05 · ẩn bài sau khi bảng đã chốt: dòng của người đó vẫn tính lại ngay, dù không còn nhịp nào chạy cho kỳ thi này")
    void ba05_an_sau_khi_chot() {
        long id = du.kyThi("ICPC", batDau, bayGio.minus(Duration.ofMinutes(30)), null, true);
        long a = du.nguoi("nguoi-a");
        long ac = du.nop(id, a, PROBLEM_ID, "AC", 100, phut(10));
        du.nop(id, a, PROBLEM_ID, "AC", 100, phut(40));
        updater.nhip();
        updater.nhip();
        assertThat(jdbc.sql("SELECT standings_settled_at IS NOT NULL FROM contests WHERE id = :c")
                .param("c", id).query(Boolean.class).single()).isTrue();

        du.anHien(ac, true);

        assertThat(dong(id, a).penaltyGiay()).as("còn lại bài AC ở phút 40").isEqualTo(40 * 60);
    }

    @Test
    @DisplayName("★ BA-06 · ẩn một bài WA nộp trước AC: bớt đúng một lần phạt 20 phút, hiện lại thì phạt quay về")
    void ba06_an_bai_sai() {
        long id = dangThi("ICPC", null);
        long a = du.nguoi("nguoi-a");
        long wa = du.nop(id, a, PROBLEM_ID, "WA", 0, phut(5));
        du.nop(id, a, PROBLEM_ID, "TLE", 0, phut(6));
        du.nop(id, a, PROBLEM_ID, "AC", 100, phut(10));
        updater.capNhat(du.doc(id));
        assertThat(dong(id, a).penaltyGiay()).isEqualTo((10 + 40) * 60);

        du.anHien(wa, true);
        assertThat(dong(id, a).penaltyGiay()).isEqualTo((10 + 20) * 60);

        du.anHien(wa, false);
        assertThat(dong(id, a).penaltyGiay()).isEqualTo((10 + 40) * 60);
    }

    @Test
    @DisplayName("BA-07 · bấm ẩn hai lần, hiện hai lần: lần thừa bị từ chối, bảng không trừ hay cộng thêm")
    void ba07_an_hien_lap_lai() {
        long id = dangThi("ICPC", null);
        long a = du.nguoi("nguoi-a");
        du.nop(id, a, PROBLEM_ID, "WA", 0, phut(5));
        long ac = du.nop(id, a, PROBLEM_ID, "AC", 100, phut(10));
        updater.capNhat(du.doc(id));
        Dong dau = dong(id, a);

        du.anHien(ac, true);
        assertThatThrownBy(() -> du.anHien(ac, true)).isInstanceOf(JudgingException.class);
        assertThat(dong(id, a).tongDiem()).isZero();

        du.anHien(ac, false);
        assertThatThrownBy(() -> du.anHien(ac, false)).isInstanceOf(JudgingException.class);
        assertThat(dong(id, a)).isEqualTo(dau);
    }

    @Test
    @DisplayName("★ BA-08 · IOI: ẩn bài cao điểm nhất thì lùi về bài cao thứ nhì, kèm đúng mốc thời gian của bài ấy")
    void ba08_ioi_lui_ve_bai_thu_nhi() {
        long id = dangThi("IOI", null);
        long a = du.nguoi("nguoi-a");
        du.nop(id, a, PROBLEM_ID, "WA", 30, phut(5));
        du.nop(id, a, PROBLEM_ID, "WA", 60, phut(10));
        long caoNhat = du.nop(id, a, PROBLEM_ID, "AC", 100, phut(20));
        updater.capNhat(du.doc(id));

        du.anHien(caoNhat, true);

        assertThat(dong(id, a)).satisfies(d -> {
            assertThat(d.tongDiem()).isEqualTo(60);
            assertThat(d.lanGhiDiemCuoi()).isEqualTo(phut(10));
        });
    }

    @Test
    @DisplayName("★ BA-09 · đang đóng băng, ẩn bài nộp SAU giờ đóng băng: điểm và hạng trên bản chụp không đổi — ẩn bài không làm lộ bài ấy AC hay WA")
    void ba09_an_bai_sau_dong_bang() {
        long id = dangThi("ICPC", phut(100));
        long a = du.nguoi("nguoi-a");
        long b = du.nguoi("nguoi-b");
        du.nop(id, a, PROBLEM_ID, "WA", 0, phut(5));
        du.nop(id, b, PROBLEM_ID, "AC", 100, phut(10));
        long sau = du.nop(id, a, PROBLEM_ID, "AC", 100, phut(110));
        updater.capNhat(du.doc(id));
        freeze.nhip();

        du.anHien(sau, true);

        assertThat(bang.top(id, 50, true)).extracting(Dong::userId).containsExactly(b, a);
        assertThat(bang.top(id, 50, true)).extracting(Dong::tongDiem).containsExactly(1, 0);
        assertThat(dong(id, a).tongDiem()).as("bảng thật thì mất điểm").isZero();
    }

    @Test
    @DisplayName("★ BA-16 · đang đóng băng, ẩn một bài nộp TRƯỚC giờ đóng băng: bản chụp của người đó được tính lại, nhưng bài AC nộp đúng freeze_at vẫn không lọt vào")
    void ba16_tinh_lai_ban_chup_khong_lo_bai_sau() {
        long id = dangThi("ICPC", phut(100));
        long a = du.nguoi("nguoi-a");
        long wa = du.nop(id, a, PROBLEM_ID, "WA", 0, phut(5));
        du.nop(id, a, PROBLEM_ID, "TLE", 0, phut(6));
        du.nop(id, a, PROBLEM_ID, "AC", 100, phut(100));
        updater.capNhat(du.doc(id));
        freeze.nhip();

        du.anHien(wa, true);

        assertThat(bang.top(id, 50, true)).singleElement().satisfies(d -> {
            assertThat(d.tongDiem()).isZero();
            assertThat(d.soBaiChoSauFreeze()).isEqualTo(1);
        });
        assertThat(dong(id, a).penaltyGiay()).as("bảng thật bớt một lần phạt")
                .isEqualTo((100 + 20) * 60);
    }

    @Test
    @DisplayName("★ BA-10 · tính lại một người không đụng dòng nào của người khác — kể cả giờ cập nhật và mốc bài")
    void ba10_khong_dung_dong_nguoi_khac() {
        long id = dangThi("ICPC", null);
        long a = du.nguoi("nguoi-a");
        du.nhieuNguoi(3).forEach(u -> du.nop(id, u, PROBLEM_ID, "AC", 100, phut(7)));
        long bai = du.nop(id, a, PROBLEM_ID, "AC", 100, phut(8));
        updater.capNhat(du.doc(id));
        List<String> truoc = dongNguoiKhac(id, a);

        du.anHien(bai, true);
        du.anHien(bai, false);

        assertThat(truoc).hasSize(3);
        assertThat(dongNguoiKhac(id, a)).isEqualTo(truoc);
    }

    private List<String> dongNguoiKhac(long contestId, long tru) {
        return jdbc.sql("""
                SELECT s::text FROM contest_standings s
                 WHERE contest_id = :c AND user_id <> :u ORDER BY user_id
                """).param("c", contestId).param("u", tru).query(String.class).list();
    }

    @Test
    @DisplayName("BA-11 · ẩn một bài luyện tập: không đụng tới bảng nào, không phát sự kiện bảng xếp hạng")
    void ba11_an_bai_luyen_tap() {
        long bai = du.nop(null, USER_ID, PROBLEM_ID, "AC", 100, phut(5));

        du.anHien(bai, true);

        assertThat(redis.keys("oj:standings:*")).isEmpty();
    }

    @Test
    @DisplayName("★ BA-12 · ẩn bài thì lượt xem kế tiếp thấy ngay, không đợi cache hết hạn 60 giây")
    void ba12_cache_bi_xoa_ngay() {
        long id = dangThi("ICPC", null);
        long a = du.nguoi("nguoi-a");
        long bai = du.nop(id, a, PROBLEM_ID, "AC", 100, phut(5));
        updater.capNhat(du.doc(id));
        du.napCache(id);
        assertThat(bangQuaCache.top(id, 50, false)).hasSize(1);

        du.anHien(bai, true);

        assertThat(bangQuaCache.top(id, 50, false)).isEmpty();
    }

    @Test
    @DisplayName("★ BA-13 · tính lại một người không kéo sớm bài đang phải đứng chờ: bài AC sau một bài chưa chấm chỉ vào bảng khi tới lượt")
    void ba13_khong_vuot_moc() {
        long id = dangThi("ICPC", null);
        long a = du.nguoi("nguoi-a");
        long wa = du.nop(id, a, PROBLEM_ID, "WA", 0, phut(1));
        updater.capNhat(du.doc(id));
        long cho = du.nopCho(id, du.nguoi("dang-cham"), PROBLEM_ID, phut(2));
        du.nop(id, a, PROBLEM_ID, "AC", 100, phut(3));

        du.anHien(wa, true);
        du.anHien(wa, false);
        updater.capNhat(du.doc(id));
        assertThat(bang.cuaNguoi(id, a, false).map(Dong::soBaiDat).orElse(0)).isZero();

        du.cham(cho, "WA", 0);
        updater.capNhat(du.doc(id));
        assertThat(dong(id, a).soBaiDat()).isEqualTo(1);
        assertThat(dong(id, a).penaltyGiay()).isEqualTo((3 + 20) * 60);
    }

    @Test
    @DisplayName("★ BA-15 · ADMIN ẩn bài đúng lúc nhịp cập nhật đang ghi chính bài ấy: việc tính lại đứng chờ nhịp ghi xong, bảng cuối cùng không còn bài bị ẩn")
    void ba15_an_dung_luc_nhip_dang_ghi() throws Exception {
        long id = dangThi("ICPC", null);
        long bai = du.nop(id, du.nguoi("nguoi-a"), PROBLEM_ID, "AC", 100, phut(5));
        CountDownLatch nhipSapGhi = new CountDownLatch(1);
        FutureTask<Integer> capNhat = new FutureTask<>(() -> updater.capNhat(du.doc(id)));
        Thread nhip = new Thread(capNhat);
        DiemHenSql.hen(nhip, "INSERT INTO contest_standings", nhipSapGhi, du::coLuotChoKhoa);

        nhip.start();
        assertThat(nhipSapGhi.await(10, TimeUnit.SECONDS)).isTrue();
        du.anHien(bai, true);

        assertThat(capNhat.get(20, TimeUnit.SECONDS)).as("nhịp đã ghi bài ấy").isEqualTo(1);
        assertThat(bang.top(id, 50, false)).isEmpty();
    }

    @Test
    @DisplayName("★ BA-14 · đang thi: ẩn rồi hiện lại bài DUY NHẤT của người giữ mốc cao nhất → nhịp sau điểm quay về đủ")
    void ba14_nguoi_giu_moc_cao_nhat() {
        long id = dangThi("ICPC", null);
        long a = du.nguoi("nguoi-a");
        long b = du.nguoi("giu-moc");
        du.nop(id, a, PROBLEM_ID, "AC", 100, phut(5));
        long bai = du.nop(id, b, PROBLEM_ID, "AC", 100, phut(6));
        updater.capNhat(du.doc(id));
        List<Dong> dau = bang.top(id, 50, false);

        du.anHien(bai, true);
        assertThat(bang.cuaNguoi(id, b, false)).isEmpty();
        du.anHien(bai, false);
        updater.capNhat(du.doc(id));

        assertThat(dau).hasSize(2);
        assertThat(bang.top(id, 50, false)).isEqualTo(dau);
    }
}
