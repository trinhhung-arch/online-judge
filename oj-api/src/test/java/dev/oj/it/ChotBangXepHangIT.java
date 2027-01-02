package dev.oj.it;

import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.StandingsReader.Dong;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.port.RejudgeRepository;
import dev.oj.platform.jobs.JobParams;
import dev.oj.platform.jobs.JobRepository;
import dev.oj.platform.jobs.JobType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class ChotBangXepHangIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired JdbcStandingsReader bang;
    @Autowired StandingsUpdater updater;
    @Autowired RejudgeRepository rejudge;
    @Autowired JobRepository jobs;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    @AfterEach
    void huyDiemHen() {
        DiemHenSql.huyHet();
    }

    private Instant truoc(int phut) {
        return bayGio.minus(Duration.ofMinutes(phut));
    }

    private long vuaKetThuc() {
        return du.kyThi("ICPC", truoc(180), truoc(10), null, true);
    }

    private Integer soBaiDat(long id, long userId, boolean dongBang) {
        return bang.cuaNguoi(id, userId, dongBang).map(Dong::soBaiDat).orElse(null);
    }

    @Test
    @DisplayName("★ DS-28 · bài bị lỗi máy chấm (IE), ADMIN chấm lại ra AC trước khi bảng chốt → bảng chốt có điểm của bài đó")
    void ds28_cham_lai_ie_truoc_luc_chot() {
        long id = vuaKetThuc();
        long a = du.nguoi("bi-ie");
        long bai = du.nopCho(id, a, PROBLEM_ID, truoc(60));
        du.chamHet(Verdict.IE);
        updater.capNhat(du.doc(id));

        rejudge.dayVaoHangDoi(List.of(bai));
        du.chamHet(Verdict.AC);
        updater.nhip();

        assertThat(du.daChot(id)).isTrue();
        assertThat(soBaiDat(id, a, false)).isEqualTo(1);
    }

    @Test
    @DisplayName("★ DS-28 · việc chấm lại cả đề còn sống mà hàng đợi vừa trống giữa hai lô → chưa chốt; việc xong mới chốt, theo kết quả mới")
    void ds28_doi_viec_cham_lai_xong() {
        long id = vuaKetThuc();
        List<Long> nguoi = du.nhieuNguoi(2);
        List<Long> bai = nguoi.stream().map(u -> du.nopCho(id, u, PROBLEM_ID, truoc(60))).toList();
        du.chamHet(Verdict.AC);
        updater.capNhat(du.doc(id));
        long viec = jobs.tao(JobType.REJUDGE, Map.of(JobParams.PROBLEM_ID, PROBLEM_ID), ADMIN_ID);

        rejudge.dayVaoHangDoi(List.of(bai.getFirst()));
        du.chamHet(Verdict.WA);
        updater.nhip();
        assertThat(du.daChot(id)).as("mới chấm lại xong lô đầu").isFalse();

        rejudge.dayVaoHangDoi(List.of(bai.getLast()));
        du.chamHet(Verdict.WA);
        xong(viec);
        updater.nhip();
        assertThat(du.daChot(id)).isTrue();
        assertThat(nguoi).allSatisfy(u -> assertThat(soBaiDat(id, u, false)).isZero());
    }

    @Test
    @DisplayName("★ DS-28 · bài được đẩy đi chấm lại đúng lúc nhịp cuối sắp chốt → chưa chốt; chấm lại xong mới chốt, theo kết quả mới")
    void ds28_cham_lai_dung_luc_sap_chot() throws InterruptedException {
        long id = vuaKetThuc();
        long a = du.nguoi("nguoi-a");
        long bai = du.nopCho(id, a, PROBLEM_ID, truoc(60));
        du.chamHet(Verdict.AC);
        updater.capNhat(du.doc(id));

        CountDownLatch sapChot = new CountDownLatch(1);
        CountDownLatch daDay = new CountDownLatch(1);
        Thread nhip = new Thread(updater::nhip, "nhip-chot");
        DiemHenSql.hen(nhip, "SELECT standings_settled_at", sapChot, () -> daDay.getCount() == 0);
        nhip.start();
        assertThat(sapChot.await(10, TimeUnit.SECONDS)).isTrue();
        rejudge.dayVaoHangDoi(List.of(bai));
        daDay.countDown();
        nhip.join();
        assertThat(du.daChot(id)).isFalse();

        du.chamHet(Verdict.WA);
        updater.nhip();
        assertThat(du.daChot(id)).isTrue();
        assertThat(soBaiDat(id, a, false)).isZero();
    }

    @Test
    @DisplayName("★ DS-28 · quá nhiều người phải tính lại thì mỗi nhịp chỉ làm một phần rồi nhường kỳ thi khác; tính hết mới chốt")
    void ds28_nhieu_nguoi_lech_thi_lam_dan() {
        long id = vuaKetThuc();
        List<Long> nguoi = du.nhieuNguoi(3);
        List<Long> bai = nguoi.stream().map(u -> du.nopCho(id, u, PROBLEM_ID, truoc(60))).toList();
        du.chamHet(Verdict.AC);
        updater.capNhat(du.doc(id));
        rejudge.dayVaoHangDoi(bai);
        du.chamHet(Verdict.WA);

        AtomicInteger soLanXemGio = new AtomicInteger();
        InstantSource moiLanXemLaQuaMotNhip =
                () -> bayGio.plusSeconds(60 + 3L * soLanXemGio.incrementAndGet());
        var bus = new DuLieuBang.BusGhiLai();
        StandingsUpdater cham = du.updater(500, moiLanXemLaQuaMotNhip.withZone(ZoneOffset.UTC), bus,
                du.giaoDich());
        for (int daTinhLai = 1; daTinhLai <= 3; daTinhLai++) {
            assertThat(du.daChot(id)).isFalse();
            cham.nhip();
            assertThat(nguoi.stream().filter(u -> soBaiDat(id, u, false) == 0)).hasSize(daTinhLai);
        }

        assertThat(du.daChot(id)).isTrue();
        assertThat(bus.daBao).containsExactly(id);
    }

    @Test
    @DisplayName("DS-28 · chấm lại đề khác, hay chỉ chấm lại bài mang bộ test cũ sau khi đổi bộ test → không giữ bảng của kỳ thi này")
    void ds28_viec_khong_lien_quan_thi_khong_doi() {
        long id = vuaKetThuc();
        du.nop(id, du.nguoi("nguoi-a"), PROBLEM_ID, "AC", 100, truoc(60));
        updater.capNhat(du.doc(id));
        jobs.tao(JobType.REJUDGE, Map.of(JobParams.PROBLEM_ID, du.de("DE-KHAC")), ADMIN_ID);
        jobs.tao(JobType.REJUDGE, Map.of(JobParams.PROBLEM_ID, PROBLEM_ID,
                JobParams.TESTDATA_VERSION, 2), ADMIN_ID);

        updater.nhip();

        assertThat(du.daChot(id)).isTrue();
    }

    @Test
    @DisplayName("★ DS-28 · kỳ thi đóng băng chờ ADMIN công bố: chấm lại trước khi chốt thì bản chụp đang cho mọi người xem cũng theo kết quả mới")
    void ds28_ban_chup_dong_bang_cung_theo() {
        long id = du.kyThi("ICPC", truoc(180), truoc(10), truoc(40), false);
        long a = du.nguoi("nguoi-a");
        long bai = du.nopCho(id, a, PROBLEM_ID, truoc(60));
        du.chamHet(Verdict.AC);
        updater.capNhat(du.doc(id));
        du.nhipDongBang(500, bayGio).nhip();
        assertThat(soBaiDat(id, a, true)).isEqualTo(1);

        rejudge.dayVaoHangDoi(List.of(bai));
        du.chamHet(Verdict.WA);
        updater.nhip();

        assertThat(du.daChot(id)).isTrue();
        assertThat(soBaiDat(id, a, false)).isZero();
        assertThat(soBaiDat(id, a, true)).isZero();
    }

    @Test
    @DisplayName("★ BA-20 · ADMIN hiện lại một bài đúng lúc bảng đang chốt → người đó vẫn có điểm")
    void ba20_hien_lai_dung_luc_chot() throws InterruptedException {
        long id = vuaKetThuc();
        du.nop(id, du.nguoi("nguoi-a"), PROBLEM_ID, "AC", 100, truoc(100));
        long b = du.nguoi("nguoi-b");
        long bai = du.nop(id, b, PROBLEM_ID, "AC", 100, truoc(90));
        du.anHien(bai, true);
        updater.capNhat(du.doc(id));
        assertThat(soBaiDat(id, b, false)).isNull();

        CountDownLatch sapGhiDauChot = new CountDownLatch(1);
        Thread nhip = new Thread(updater::nhip, "nhip-chot");
        DiemHenSql.hen(nhip, "SET standings_settled_at = ", sapGhiDauChot, du::coLuotChoKhoa);
        nhip.start();
        assertThat(sapGhiDauChot.await(10, TimeUnit.SECONDS)).isTrue();
        du.anHien(bai, false);
        nhip.join();

        assertThat(du.daChot(id)).isTrue();
        assertThat(soBaiDat(id, b, false)).isEqualTo(1);
    }

    private void xong(long viec) {
        jdbc.sql("UPDATE jobs SET status = 'DONE', finished_at = now() WHERE id = :id")
                .param("id", viec).update();
    }
}
