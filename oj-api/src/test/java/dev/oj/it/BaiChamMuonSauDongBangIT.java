package dev.oj.it;

import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.StandingsReader.Dong;
import dev.oj.contests.application.usecase.GetStandingsUseCase;
import dev.oj.contests.application.usecase.RevealStandingsUseCase;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

class BaiChamMuonSauDongBangIT extends PostgresIT {

    @Autowired
    private ApplicationContext ctx;

    @Autowired
    private StandingsUpdater updater;

    @Autowired
    private GetStandingsUseCase xem;

    @Autowired
    private RevealStandingsUseCase congBo;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private final Instant batDau = bayGio.minus(Duration.ofHours(2));
    private final Instant dongBang = bayGio.minus(Duration.ofMinutes(10));
    private DuLieuBang du;
    private long id;
    private long a;

    @BeforeEach
    void dungKyThiDangDongBang() {
        du = new DuLieuBang(ctx);
        id = du.kyThi("ICPC", batDau, bayGio.plus(Duration.ofHours(1)), dongBang, true);
        a = du.nguoi("nop-sat-gio");
    }

    @Test
    @DisplayName("★ DB-29 · nộp TRƯỚC giờ đóng băng, chấm xong SAU lúc chụp: có ngay trên bảng mọi người xem, không đợi công bố")
    void db29_cham_xong_sau_luc_chup() {
        long b = du.nguoi("nop-sau-dong-bang");
        long baiA = du.nopCho(id, a, PROBLEM_ID, dongBang.minusSeconds(20));
        long baiB = du.nopCho(id, b, PROBLEM_ID, dongBang.plusSeconds(20));
        nhip();
        assertThat(khachThay(a)).as("đang chờ chấm, và cache đã nạp").isEqualTo("không có dòng");

        du.cham(baiA, "AC", 100);
        du.cham(baiB, "AC", 100);
        nhip();

        assertThat(khachThay(a)).isEqualTo("đạt 1, phạt 109 phút, chờ 0");
        assertThat(khachThay(b)).as("nộp sau giờ đóng băng thì vẫn giấu").isEqualTo("đạt 0, phạt 0 phút, chờ 1");
    }

    @Test
    @DisplayName("★ DB-29 · bài sai chấm muộn cũng tính phạt: bảng công khai trùng bảng đầy đủ khi không ai nộp sau giờ đóng băng")
    void db29_bai_sai_cham_muon_tinh_phat() {
        long saiSom = du.nopCho(id, a, PROBLEM_ID, dongBang.minusSeconds(300));
        du.cham(saiSom, "WA", 0);
        long saiMuon = du.nopCho(id, a, PROBLEM_ID, dongBang.minusSeconds(200));
        long dung = du.nopCho(id, a, PROBLEM_ID, dongBang.minusSeconds(100));
        nhip();

        du.cham(saiMuon, "WA", 0);
        nhip();
        du.cham(dung, "AC", 100);
        nhip();

        assertThat(khachThay(a)).isEqualTo("đạt 1, phạt 148 phút, chờ 0");
        ketThucRoiCongBo();
        assertThat(khachThay(a)).as("sau khi công bố").isEqualTo("đạt 1, phạt 148 phút, chờ 0");
    }

    @Test
    @DisplayName("★ DB-36 · ẩn rồi hiện một bài KHÁC của người đó: dòng công khai không đổi")
    void db36_an_hien_bai_khac() {
        long baiKhac = du.nop(id, a, PROBLEM_ID, "CE", 0, dongBang.minusSeconds(600));
        long bai = du.nopCho(id, a, PROBLEM_ID, dongBang.minusSeconds(20));
        nhip();
        du.cham(bai, "AC", 100);
        nhip();
        String truoc = khachThay(a);

        du.anHien(baiKhac, true);
        du.anHien(baiKhac, false);
        nhip();

        assertThat(khachThay(a)).isEqualTo(truoc).startsWith("đạt 1");
    }

    @Test
    @DisplayName("★ DB-37 · chụp bù không kéo theo kết quả bài nộp SAU giờ đóng băng của chính người đó")
    void db37_khong_lo_bai_sau_dong_bang() {
        long deB = du.de("DE-B");
        du.gan(id, deB, "B", 100);
        long muon = du.nopCho(id, a, PROBLEM_ID, dongBang.minusSeconds(20));
        long sauB = du.nopCho(id, a, deB, dongBang.plusSeconds(60));
        nhip();

        du.cham(sauB, "AC", 100);
        du.cham(muon, "AC", 100);
        nhip();

        assertThat(khachThay(a)).isEqualTo("đạt 1, phạt 109 phút, chờ 1");
        ketThucRoiCongBo();
        assertThat(khachThay(a)).startsWith("đạt 2");
    }

    @Test
    @DisplayName("DB-37 · IOI: điểm của bài chấm muộn vào bảng công khai, điểm của bài nộp sau giờ đóng băng thì không")
    void db37_ioi() {
        jdbc.sql("UPDATE contests SET format = 'IOI' WHERE id = :c").param("c", id).update();
        long muon = du.nopCho(id, a, PROBLEM_ID, dongBang.minusSeconds(20));
        long sau = du.nopCho(id, a, PROBLEM_ID, dongBang.plusSeconds(20));
        nhip();

        du.cham(muon, "WA", 40);
        du.cham(sau, "AC", 100);
        nhip();

        assertThat(dongCua(a)).extracting(Dong::tongDiem, Dong::soBaiChoSauFreeze).containsExactly(40, 1);
    }

    @Test
    @DisplayName("★ DB-38 · dựng lại bảng lúc chưa công bố: chỉ chụp lại người có bài chấm muộn, không chụp lại cả phòng thi")
    void db38_dung_lai_chi_chup_bu_nguoi_cham_muon() {
        long b = du.nguoi("cham-kip");
        du.nop(id, b, PROBLEM_ID, "AC", 100, dongBang.minusSeconds(600));
        long muon = du.nopCho(id, a, PROBLEM_ID, dongBang.minusSeconds(20));
        nhip();
        du.cham(muon, "AC", 100);
        // Dấu riêng trên bản chụp: còn nguyên nghĩa là dòng ấy không bị chụp lại.
        jdbc.sql("UPDATE contest_standings_frozen SET penalty_seconds = 7 WHERE contest_id = :c")
                .param("c", id).update();

        updater.xoaTrang(id);
        updater.capNhat(du.doc(id));

        assertThat(khachThay(a)).isEqualTo("đạt 1, phạt 109 phút, chờ 0");
        assertThat(dongCua(b).penaltyGiay()).isEqualTo(7);
    }

    @Test
    @DisplayName("★ DB-39 · giờ chấm đóng dấu trước lúc chụp nhưng kết quả ghi xong sau lúc chụp: vẫn được chụp bù")
    void db39_ghi_xong_muon_hon_gio_cham() {
        long muon = du.nopCho(id, a, PROBLEM_ID, dongBang.minusSeconds(20));
        nhip();
        du.cham(muon, "AC", 100);
        jdbc.sql("UPDATE submissions SET judged_at = :luc WHERE id = :s")
                .param("luc", DuLieuBang.gio(bayGio.minusSeconds(2))).param("s", muon).update();

        nhip();

        assertThat(khachThay(a)).startsWith("đạt 1");
    }

    @Test
    @DisplayName("DB-41 · chấm lại một bài nộp trước giờ đóng băng rồi dựng lại bảng trước khi công bố: bản chụp theo verdict mới")
    void db41_cham_lai_roi_dung_lai() {
        long bai = du.nop(id, a, PROBLEM_ID, "WA", 0, dongBang.minusSeconds(600));
        nhip();
        assertThat(khachThay(a)).startsWith("đạt 0");

        du.cham(bai, "AC", 100);
        updater.xoaTrang(id);
        nhip();

        assertThat(khachThay(a)).isEqualTo("đạt 1, phạt 100 phút, chờ 0");
    }

    private void nhip() {
        updater.capNhat(du.doc(id));
        du.nhipDongBang(500, bayGio).nhip();
    }

    private void ketThucRoiCongBo() {
        jdbc.sql("UPDATE contests SET ends_at = now() - interval '1 second' WHERE id = :c").param("c", id).update();
        try (var admin = GiaLapDanhTinh.dongVai(ADMIN_ID, "admin", Role.ADMIN)) {
            congBo.thucHien(id);
        }
    }

    private Dong dongCua(long userId) {
        return xem.thucHien(id, null).top().stream()
                .filter(d -> d.userId() == userId).findFirst().orElse(null);
    }

    private String khachThay(long userId) {
        Dong d = dongCua(userId);
        return d == null ? "không có dòng" : "đạt " + d.soBaiDat() + ", phạt " + d.penaltyGiay() / 60
                + " phút, chờ " + d.soBaiChoSauFreeze();
    }
}
