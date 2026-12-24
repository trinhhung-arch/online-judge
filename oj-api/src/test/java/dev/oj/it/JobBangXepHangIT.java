package dev.oj.it;

import dev.oj.contests.application.RebuildStandingsJob;
import dev.oj.contests.application.StandingsDriftCheckJob;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.port.StandingsReader.Dong;
import dev.oj.contests.application.port.StandingsRepository;
import dev.oj.contests.domain.ContestsException;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import dev.oj.judging.application.port.RejudgeRepository;
import dev.oj.judging.application.published.JudgingQueries;
import dev.oj.platform.jobs.JobHandler;
import dev.oj.platform.jobs.JobsException;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JobBangXepHangIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired ContestRepository contests;
    @Autowired JudgingQueries judging;
    @Autowired StandingsRepository standings;
    @Autowired JdbcStandingsReader bang;
    @Autowired StandingsUpdater updater;
    @Autowired RebuildStandingsJob rebuild;
    @Autowired StandingsDriftCheckJob drift;
    @Autowired RejudgeRepository rejudge;
    @Autowired MeterRegistry metrics;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private final Instant batDau = bayGio.minus(Duration.ofHours(3));
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    private long vuaKetThuc() {
        return du.kyThi("ICPC", batDau, bayGio.minus(Duration.ofMinutes(10)), null, true);
    }

    private List<Long> moiNguoiMotBaiAc(long id, int soNguoi) {
        List<Long> cac = du.nhieuNguoi(soNguoi);
        du.trongMotGiaoDich(() -> cac.forEach(u ->
                du.nop(id, u, PROBLEM_ID, "AC", 100, batDau.plusSeconds(60 * u))));
        return cac;
    }

    private static JobContextGia ctx(Object contestId) {
        return new JobContextGia(Map.of("contestId", contestId), ADMIN_ID);
    }

    private JobContextGia doiSoat(long id) {
        JobContextGia job = ctx(id);
        drift.chay(job);
        return job;
    }

    private String ketQuaDoiSoat(long id) {
        return jdbc.sql("""
                SELECT rows_mismatched || '/' || rows_checked FROM standings_drift_checks
                 WHERE contest_id = :c ORDER BY id DESC LIMIT 1
                """).param("c", id).query(String.class).single();
    }

    @Test
    @DisplayName("★ DS-06 / DS-07 · huỷ job dựng lại sau lô đầu rồi chạy tiếp: không xoá bảng lần hai, phần còn lại được tính nốt, bảng cuối cùng đủ")
    void ds06_ds07_huy_giua_chung_roi_chay_tiep() {
        long id = vuaKetThuc();
        moiNguoiMotBaiAc(id, 7);
        updater.capNhat(du.doc(id));
        List<Dong> dung = bang.top(id, 50, false);
        JobContextGia job = ctx(id);
        var huySauLoDau = new DuLieuBang.BusGhiLai() {
            @Override
            public void bangDaDoi(long contestId) {
                super.bangDaDoi(contestId);
                job.huy = daBao.size() == 1;
            }
        };
        var coLoBa = new RebuildStandingsJob(contests, judging, du.updater(3, bayGio, huySauLoDau),
                huySauLoDau);

        assertThatThrownBy(() -> coLoBa.chay(job)).isInstanceOf(JobsException.class);
        assertThat(bang.top(id, 50, false)).as("dừng sau đúng một lô").hasSize(3);

        job.huy = false;
        coLoBa.chay(job);

        assertThat(job.suKien).filteredOn(s -> s.startsWith("Xoá bảng")).hasSize(1);
        assertThat(job.daXongCuoi).as("lượt chạy tiếp chỉ còn 4 bài").isEqualTo(4);
        assertThat(bang.top(id, 50, false)).isEqualTo(dung);
    }

    @Test
    @DisplayName("★ DS-08 · job thiếu mã kỳ thi, mã không phải số, kỳ thi không có thật: ném đúng lỗi, không đụng dữ liệu")
    void ds08_tham_so_hong() {
        for (JobHandler job : List.of(rebuild, drift)) {
            assertThatThrownBy(() -> job.chay(new JobContextGia(Map.of(), ADMIN_ID)))
                    .isInstanceOf(ContestsException.class).hasMessageContaining("thiếu mã kỳ thi");
            assertThatThrownBy(() -> job.chay(ctx("12"))).isInstanceOf(ContestsException.class);
            assertThatThrownBy(() -> job.chay(ctx(987_654_321L)))
                    .isInstanceOf(ContestsException.class);
        }
        assertThat(jdbc.sql("SELECT count(*) FROM standings_drift_checks").query(Long.class)
                .single()).isZero();
    }

    @Test
    @DisplayName("DS-09 · dựng lại qua nhiều lô: tiến độ cộng dồn tới đúng tổng số bài, mỗi lô một sự kiện cộng một sự kiện kết thúc")
    void ds09_tien_do() {
        long id = vuaKetThuc();
        moiNguoiMotBaiAc(id, 7);
        var bus = new DuLieuBang.BusGhiLai();
        JobContextGia job = ctx(id);

        new RebuildStandingsJob(contests, judging, du.updater(3, bayGio, bus), bus).chay(job);

        assertThat(job.daXongCuoi).isEqualTo(7);
        assertThat(bus.daBao).hasSize(3 + 1);
        assertThat(job.suKien.getLast()).contains("7 bài nộp");
    }

    @Test
    @DisplayName("DS-10 / DS-19 · kỳ thi chưa có bài nào: dựng lại vẫn báo bảng đổi để xoá cache cũ; đối soát ghi 0/0, không báo lệch")
    void ds10_ds19_ky_thi_trong() {
        long id = vuaKetThuc();
        var bus = new DuLieuBang.BusGhiLai();

        new RebuildStandingsJob(contests, judging, du.updater(3, bayGio, bus), bus).chay(ctx(id));
        assertThat(bus.daBao).containsExactly(id);

        assertThat(doiSoat(id).mucSuKien).doesNotContain("ERROR");
        assertThat(ketQuaDoiSoat(id)).isEqualTo("0/0");
    }

    @Test
    @DisplayName("★ DS-11 · đối soát bắt đủ ba kiểu hỏng: thừa một dòng ma, mất một dòng, sai một con số")
    void ds11_ba_kieu_lech() {
        long id = vuaKetThuc();
        List<Long> cac = moiNguoiMotBaiAc(id, 3);
        updater.capNhat(du.doc(id));
        doiSoat(id);
        assertThat(ketQuaDoiSoat(id)).isEqualTo("0/3");

        jdbc.sql("UPDATE contest_standings SET penalty_seconds = 1 WHERE contest_id = :c")
                .param("c", id).update();
        doiSoat(id);
        assertThat(ketQuaDoiSoat(id)).isEqualTo("3/3");

        rebuild.chay(ctx(id));
        jdbc.sql("DELETE FROM contest_problem_standings WHERE contest_id = :c AND user_id = :u")
                .param("c", id).param("u", cac.get(0)).update();
        jdbc.sql("DELETE FROM contest_standings WHERE contest_id = :c AND user_id = :u")
                .param("c", id).param("u", cac.get(0)).update();
        doiSoat(id);
        assertThat(ketQuaDoiSoat(id)).as("mất một dòng").isEqualTo("1/3");

        rebuild.chay(ctx(id));
        jdbc.sql("INSERT INTO contest_standings (contest_id, user_id) VALUES (:c, :u)")
                .param("c", id).param("u", USER_ID).update();
        doiSoat(id);
        assertThat(ketQuaDoiSoat(id)).as("thừa một dòng ma").isEqualTo("1/4");
    }

    @Test
    @DisplayName("★ DS-12 / DS-13 · lệch 12 dòng: đếm đủ 12 nhưng chỉ ghi 10 mẫu; sự kiện mức ERROR và metric = 12 — dựng lại xong thì metric về 0, sự kiện INFO")
    void ds12_ds13_mau_va_canh_bao() {
        long id = vuaKetThuc();
        moiNguoiMotBaiAc(id, 12);
        updater.capNhat(du.doc(id));
        jdbc.sql("UPDATE contest_standings SET total_score = 9 WHERE contest_id = :c")
                .param("c", id).update();

        assertThat(doiSoat(id).mucSuKien).endsWith("ERROR");
        assertThat(soLechTrenMetric()).isEqualTo(12);
        assertThat(jdbc.sql("""
                SELECT (detail ->> 'soDongLech') || ' lệch, ' ||
                       (SELECT count(*) FROM jsonb_object_keys(detail -> 'mau')) || ' mẫu'
                  FROM standings_drift_checks WHERE contest_id = :c
                """).param("c", id).query(String.class).single()).isEqualTo("12 lệch, 10 mẫu");

        rebuild.chay(ctx(id));

        assertThat(doiSoat(id).mucSuKien).doesNotContain("ERROR");
        assertThat(soLechTrenMetric()).isZero();
    }

    private double soLechTrenMetric() {
        return metrics.get("oj.standings.drift").gauge().value();
    }

    @Test
    @DisplayName("★ DS-14 · biên của danh sách cần soát: đúng giờ bắt đầu thì soát, kết thúc đúng mép cửa sổ thì thôi, lần soát trước đúng mép nhịp thì soát lại")
    void ds14_bien_danh_sach_can_soat() {
        Instant ketThuc = bayGio.minus(Duration.ofMinutes(10));
        long id = vuaKetThuc();
        Instant xaXua = Instant.EPOCH;

        assertThat(standings.canSoatLech(batDau, xaXua, xaXua)).contains(id);
        assertThat(standings.canSoatLech(batDau.minusMillis(1), xaXua, xaXua)).doesNotContain(id);
        assertThat(standings.canSoatLech(bayGio, ketThuc.minusMillis(1), xaXua)).contains(id);
        assertThat(standings.canSoatLech(bayGio, ketThuc, xaXua)).doesNotContain(id);

        doiSoat(id);
        Instant lanTruoc = bayGio.minus(Duration.ofMinutes(15));
        jdbc.sql("UPDATE standings_drift_checks SET checked_at = :luc WHERE contest_id = :c")
                .param("luc", DuLieuBang.gio(lanTruoc)).param("c", id).update();
        assertThat(standings.canSoatLech(bayGio, xaXua, lanTruoc)).contains(id);
        assertThat(standings.canSoatLech(bayGio, xaXua, lanTruoc.minusMillis(1)))
                .doesNotContain(id);
    }

    @Test
    @DisplayName("★ DS-22 · chấm lại khi bảng chưa chốt: bài đang chấm lại giữ bảng chưa chốt; chấm xong thì chốt theo verdict CŨ, đối soát báo đúng một dòng lệch, dựng lại thì hết (ADR 021)")
    void ds22_cham_lai_khi_chua_chot() {
        long id = vuaKetThuc();
        long a = moiNguoiMotBaiAc(id, 3).get(0);
        updater.capNhat(du.doc(id));
        long bai = jdbc.sql("SELECT id FROM submissions WHERE contest_id = :c AND user_id = :u")
                .param("c", id).param("u", a).query(Long.class).single();

        rejudge.dayVaoHangDoi(List.of(bai));
        updater.nhip();
        assertThat(daChot(id)).as("còn bài đang chấm lại").isFalse();

        du.cham(bai, "WA", 0);
        updater.nhip();
        assertThat(daChot(id)).isTrue();
        assertThat(bang.cuaNguoi(id, a, false).orElseThrow().soBaiDat()).isEqualTo(1);
        assertThat(doiSoat(id).mucSuKien).endsWith("ERROR");
        assertThat(ketQuaDoiSoat(id)).isEqualTo("1/3");

        rebuild.chay(ctx(id));
        doiSoat(id);
        assertThat(ketQuaDoiSoat(id)).isEqualTo("0/3");
        assertThat(bang.cuaNguoi(id, a, false).orElseThrow().soBaiDat()).isZero();
    }

    private boolean daChot(long id) {
        return jdbc.sql("SELECT standings_settled_at IS NOT NULL FROM contests WHERE id = :c")
                .param("c", id).query(Boolean.class).single();
    }

    @Test
    @DisplayName("★ DS-21 · có bài bị ẩn: bảng đã tính lại thì đối soát không báo lệch, và dựng lại cũng không đưa bài ấy về")
    void ds21_bai_an_khong_gay_lech() {
        long id = vuaKetThuc();
        long a = du.nguoi("nguoi-a");
        du.nop(id, a, PROBLEM_ID, "WA", 0, batDau.plusSeconds(60));
        long ac = du.nop(id, a, PROBLEM_ID, "AC", 100, batDau.plusSeconds(120));
        updater.capNhat(du.doc(id));
        du.anHien(ac, true);

        doiSoat(id);
        assertThat(ketQuaDoiSoat(id)).isEqualTo("0/1");

        rebuild.chay(ctx(id));
        assertThat(bang.cuaNguoi(id, a, false).orElseThrow().soBaiDat()).isZero();
    }
}
