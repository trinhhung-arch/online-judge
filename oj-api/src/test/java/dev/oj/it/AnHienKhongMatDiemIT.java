package dev.oj.it;

import dev.oj.contests.application.RebuildStandingsJob;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.StandingsReader.Dong;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.port.RejudgeRepository;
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

class AnHienKhongMatDiemIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired JdbcStandingsReader bang;
    @Autowired StandingsUpdater updater;
    @Autowired RejudgeRepository rejudge;
    @Autowired RebuildStandingsJob dungLai;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    private Instant truoc(int phut) {
        return bayGio.minus(Duration.ofMinutes(phut));
    }

    private long dangThi() {
        return du.kyThi("ICPC", truoc(180), bayGio.plusSeconds(3600), null, true);
    }

    private long vuaKetThuc() {
        return du.kyThi("ICPC", truoc(180), truoc(10), null, true);
    }

    @Test
    @DisplayName("★ BA-02 · bảng đã chốt, ADMIN ẩn nhầm bài DUY NHẤT của người nộp cuối cùng rồi hiện lại → điểm phải quay về (FR-SUB-09)")
    void ba02_an_roi_hien_sau_khi_chot() {
        long id = vuaKetThuc();
        du.nop(id, du.nguoi("nguoi-a"), PROBLEM_ID, "AC", 100, truoc(100));
        long b = du.nguoi("nop-cuoi-cung");
        long bai = du.nop(id, b, PROBLEM_ID, "AC", 100, truoc(90));
        updater.nhip();
        updater.nhip();
        assertThat(bang.top(id, 50, false)).hasSize(2);

        du.anHien(bai, true);
        du.anHien(bai, false);
        updater.nhip();

        assertThat(bang.cuaNguoi(id, b, false)).map(Dong::soBaiDat).hasValue(1);
    }

    @Test
    @DisplayName("★ BA-03 · ẩn một bài đang chờ chấm rồi hiện lại trước khi có verdict → verdict vẫn phải vào bảng")
    void ba03_an_roi_hien_bai_dang_cho() {
        long id = dangThi();
        long a = du.nguoi("nguoi-a");
        long cho = du.nopCho(id, a, PROBLEM_ID, truoc(60));
        du.nop(id, du.nguoi("nguoi-b"), PROBLEM_ID, "AC", 100, truoc(50));
        du.anHien(cho, true);
        updater.capNhat(du.doc(id));
        du.anHien(cho, false);

        du.cham(cho, "AC", 100);
        updater.capNhat(du.doc(id));

        assertThat(bang.cuaNguoi(id, a, false)).map(Dong::soBaiDat).hasValue(1);
    }

    @Test
    @DisplayName("★ BA-17 · đang chấm lại bài AC của một người thì ADMIN ẩn một bài KHÁC của họ → chấm lại xong, điểm của bài AC phải còn")
    void ba17_an_bai_khac_luc_dang_cham_lai() {
        long id = vuaKetThuc();
        long a = du.nguoi("nguoi-a");
        long ac = du.nop(id, a, PROBLEM_ID, "AC", 100, truoc(100));
        long wa = du.nop(id, a, PROBLEM_ID, "WA", 0, truoc(90));
        updater.nhip();
        updater.nhip();

        rejudge.dayVaoHangDoi(List.of(ac));
        du.anHien(wa, true);
        du.cham(ac, "AC", 100);
        updater.nhip();

        assertThat(bang.cuaNguoi(id, a, false)).map(Dong::soBaiDat).hasValue(1);
    }

    @Test
    @DisplayName("★ BA-18 · bảng đã chốt rồi đề mới chấm lại ra kết quả khác: ẩn và hiện lại bài của một người → vẫn tính theo verdict lúc chốt như mọi người; dựng lại thì cả bảng theo verdict mới")
    void ba18_an_hien_sau_khi_cham_lai() {
        long id = vuaKetThuc();
        List<Long> bai = du.nhieuNguoi(3).stream()
                .map(u -> du.nopCho(id, u, PROBLEM_ID, truoc(60))).toList();
        du.chamHet(Verdict.AC);
        updater.nhip();
        updater.nhip();

        rejudge.dayVaoHangDoi(bai);
        du.chamHet(Verdict.WA);
        anRoiHien(bai.getFirst());
        assertThat(bang.top(id, 50, false)).extracting(Dong::soBaiDat).containsExactly(1, 1, 1);

        dungLai.chay(new JobContextGia(Map.of("contestId", id), ADMIN_ID));
        updater.nhip();
        anRoiHien(bai.getFirst());
        assertThat(bang.top(id, 50, false)).extracting(Dong::soBaiDat).containsExactly(0, 0, 0);
    }

    @Test
    @DisplayName("★ BA-19 · chấm lại ra kết quả khác khi bảng chưa chốt → chốt rồi thì mọi người cùng theo kết quả mới, ẩn và hiện lại bài của ai cũng vậy")
    void ba19_cham_lai_truoc_luc_chot_roi_an_hien() {
        long id = vuaKetThuc();
        List<Long> bai = du.nhieuNguoi(3).stream()
                .map(u -> du.nopCho(id, u, PROBLEM_ID, truoc(60))).toList();
        du.chamHet(Verdict.AC);
        updater.nhip();

        rejudge.dayVaoHangDoi(bai);
        du.chamHet(Verdict.WA);
        updater.nhip();
        anRoiHien(bai.getFirst());

        assertThat(bang.top(id, 50, false)).extracting(Dong::soBaiDat).containsExactly(0, 0, 0);
    }

    private void anRoiHien(long bai) {
        du.anHien(bai, true);
        du.anHien(bai, false);
    }
}
