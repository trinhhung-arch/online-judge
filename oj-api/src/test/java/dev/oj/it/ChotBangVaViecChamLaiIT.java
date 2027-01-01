package dev.oj.it;

import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.StandingsReader.Dong;
import dev.oj.contests.application.usecase.GetStandingsUseCase;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import dev.oj.contract.Verdict;
import dev.oj.platform.jobs.JobParams;
import dev.oj.platform.jobs.JobRepository;
import dev.oj.platform.jobs.JobRunner;
import dev.oj.platform.jobs.JobStatus;
import dev.oj.platform.jobs.JobType;
import dev.oj.platform.jobs.application.usecase.CancelJobUseCase;
import dev.oj.platform.settings.SystemSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ChotBangVaViecChamLaiIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired JdbcStandingsReader bang;
    @Autowired StandingsUpdater updater;
    @Autowired GetStandingsUseCase xemBang;
    @Autowired JobRepository jobs;
    @Autowired JobRunner chayViecNen;
    @Autowired CancelJobUseCase huyViec;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private DuLieuBang du;
    private List<Long> nguoi;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
        nguoi = du.nhieuNguoi(4);
    }

    private Instant truoc(int phut) {
        return bayGio.minus(Duration.ofMinutes(phut));
    }

    private long kyThiVuaXongCaBonDeuDat(Instant dongBang) {
        long id = du.kyThi("ICPC", truoc(180), truoc(10), dongBang, true);
        nguoi.forEach(u -> du.nopCho(id, u, PROBLEM_ID, truoc(60)));
        du.chamHet(Verdict.AC);
        updater.capNhat(du.doc(id));
        return id;
    }

    private long taoViecChamLai() {
        return jobs.tao(JobType.REJUDGE, Map.of(JobParams.PROBLEM_ID, PROBLEM_ID), ADMIN_ID);
    }

    private void chayMotLuotViecNen() {
        // Việc phải chờ lâu thì nghỉ oj.jobs.pause mới được nhận lại: coi như đã nghỉ đủ giờ.
        jdbc.sql("UPDATE jobs SET lease_until = NULL WHERE status = 'PAUSED'").update();
        ReflectionTestUtils.invokeMethod(chayViecNen, "motLuot");
    }

    private JobStatus trangThai(long viec) {
        return jobs.timTheoId(viec).orElseThrow().status();
    }

    private void chamLaiChoToiHet(long viec) {
        for (int i = 0; i < 10 && trangThai(viec) != JobStatus.DONE; i++) {
            chayMotLuotViecNen();
            du.chamHet(Verdict.WA);
        }
        assertThat(trangThai(viec)).isEqualTo(JobStatus.DONE);
    }

    private List<Integer> soBaiDat(long id) {
        return nguoi.stream()
                .map(u -> bang.cuaNguoi(id, u, false).map(Dong::soBaiDat).orElse(null)).toList();
    }

    private boolean khachThayDongBang(long id) {
        return xemBang.thucHien(id, null).dongBang();
    }

    @ParameterizedTest(name = "việc chấm lại {0}")
    @EnumSource(value = JobStatus.class, names = {"CANCELLED", "FAILED"})
    @DisplayName("★ DS-29 · việc chấm lại đang dở thì bị huỷ, hoặc hỏng → nhịp kế chốt bảng theo đúng kết quả lúc ấy, không chờ mãi")
    void ds29_viec_cham_lai_dung_nua_chung(JobStatus ketCuc) {
        long id = kyThiVuaXongCaBonDeuDat(null);
        long viec = taoViecChamLai();
        chayMotLuotViecNen();
        du.chamHet(Verdict.WA);
        updater.nhip();
        assertThat(trangThai(viec)).isEqualTo(JobStatus.PAUSED);
        assertThat(du.daChot(id)).isFalse();

        if (ketCuc == JobStatus.CANCELLED) {
            AdminHaiLop.lam(() -> huyViec.thucHien(viec));
        } else {
            jobs.ketThuc(viec, JobStatus.FAILED, "hỏng", bayGio);
        }
        updater.nhip();

        assertThat(du.daChot(id)).isTrue();
        assertThat(soBaiDat(id)).as("hai bài đầu đã chấm lại, hai bài sau chưa").containsExactly(0, 0, 1, 1);
    }

    @Test
    @DisplayName("★ DS-30 · công tắc chấm lại bị tắt giữa chừng → bảng chưa chốt và chưa tự công bố; bật lại, chấm xong thì chốt theo kết quả mới rồi công bố")
    void ds30_cong_tac_tat_roi_bat() {
        long id = kyThiVuaXongCaBonDeuDat(truoc(40));
        du.nhipDongBang(500, bayGio).nhip();
        long viec = taoViecChamLai();
        congTac.dat(SystemSettings.REJUDGE, false, ADMIN_ID);
        for (int i = 0; i < 3; i++) {
            chayMotLuotViecNen();
            updater.nhip();
        }
        assertThat(trangThai(viec)).isEqualTo(JobStatus.PAUSED);
        assertThat(du.daChot(id)).isFalse();
        assertThat(khachThayDongBang(id)).isTrue();

        congTac.dat(SystemSettings.REJUDGE, true, ADMIN_ID);
        chamLaiChoToiHet(viec);
        assertThat(khachThayDongBang(id)).as("chấm lại xong nhưng chưa tới nhịp chốt").isTrue();
        updater.nhip();

        assertThat(du.daChot(id)).isTrue();
        assertThat(khachThayDongBang(id)).isFalse();
        assertThat(soBaiDat(id)).containsOnly(0);
    }

    @Test
    @DisplayName("★ DS-31 · bảng đã chốt, ADMIN dựng lại trong lúc việc chấm lại đang dở → chưa chốt lại khi việc ấy còn chạy; xong thì đủ người, theo kết quả mới")
    void ds31_dung_lai_khi_dang_cham_lai() {
        long id = kyThiVuaXongCaBonDeuDat(null);
        updater.nhip();
        assertThat(du.daChot(id)).isTrue();
        long chamLai = taoViecChamLai();
        chayMotLuotViecNen();
        long dungLai = jobs.tao(JobType.LEADERBOARD_REBUILD, Map.of("contestId", id), ADMIN_ID);
        chayMotLuotViecNen();
        assertThat(trangThai(dungLai)).isEqualTo(JobStatus.DONE);

        du.chamHet(Verdict.WA);
        updater.nhip();
        updater.nhip();
        assertThat(du.daChot(id)).as("hai bài đầu xong, việc chấm lại còn hai bài").isFalse();

        chamLaiChoToiHet(chamLai);
        updater.nhip();
        updater.nhip();
        assertThat(du.daChot(id)).isTrue();
        assertThat(soBaiDat(id)).containsExactly(0, 0, 0, 0);
    }

    @Test
    @DisplayName("★ DS-32 · đang chấm lại dở thì một kỳ thi khác bắt đầu → việc chấm lại nghỉ, kỳ thi cũ chưa chốt; kỳ thi kia hết giờ thì chấm nốt rồi chốt")
    void ds32_ky_thi_khac_bat_dau_giua_chung() {
        long id = kyThiVuaXongCaBonDeuDat(null);
        long viec = taoViecChamLai();
        chayMotLuotViecNen();
        du.chamHet(Verdict.WA);
        long khac = du.kyThi("ICPC", truoc(1), bayGio.plusSeconds(3600), null, true);
        for (int i = 0; i < 3; i++) {
            chayMotLuotViecNen();
            du.chamHet(Verdict.WA);
            updater.nhip();
        }
        assertThat(trangThai(viec)).isEqualTo(JobStatus.PAUSED);
        assertThat(du.daChot(id)).isFalse();

        jdbc.sql("UPDATE contests SET ends_at = :luc WHERE id = :id")
                .param("luc", DuLieuBang.gio(bayGio)).param("id", khac).update();
        chamLaiChoToiHet(viec);
        updater.nhip();
        assertThat(du.daChot(id)).isTrue();
        assertThat(soBaiDat(id)).containsOnly(0);
    }

    @Test
    @DisplayName("★ BA-21 · hết ân hạn mà bài còn chờ chấm là một bài đã bị ẩn → bảng vẫn chờ nó; chấm xong thì chốt, bài ẩn không có điểm")
    void ba21_bai_an_con_cho_cham() {
        long id = du.kyThi("ICPC", truoc(180), truoc(10), null, true);
        long bai = du.nopCho(id, nguoi.getFirst(), PROBLEM_ID, truoc(60));
        du.nop(id, nguoi.getLast(), PROBLEM_ID, "AC", 100, truoc(50));
        du.anHien(bai, true);
        updater.nhip();
        updater.nhip();
        assertThat(du.daChot(id)).isFalse();

        du.chamHet(Verdict.AC);
        updater.nhip();
        updater.nhip();
        assertThat(du.daChot(id)).isTrue();
        assertThat(soBaiDat(id)).containsExactly(null, null, null, 1);
    }
}
