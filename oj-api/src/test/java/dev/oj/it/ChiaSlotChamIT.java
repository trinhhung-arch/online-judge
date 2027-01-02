package dev.oj.it;

import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.port.RejudgeRepository;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase.Outcome;
import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class ChiaSlotChamIT extends PostgresIT {

    private static final ClaimRequestDto SLOT = ClaimRequestDto.single("mac-m1max-host", "arm64");
    private static final int SO_SLOT = 6;
    private static final String CAU_NGAY_SAU_KHI_NHAN = "SET status = 'JUDGING'";

    @Autowired SubmitSolutionUseCase nopBai;
    @Autowired ClaimJudgeJobUseCase nhanBai;
    @Autowired RecordJudgeResultUseCase ghiKetQua;
    @Autowired RejudgeRepository chamLai;
    @Autowired ContestRepository contests;
    @Autowired ApplicationContext ctx;
    @Autowired @Qualifier("judgeJdbcClient") JdbcClient ketNoiCham;

    @AfterEach
    void huyDiemHen() {
        DiemHenSql.huyHet();
    }

    @Test
    @DisplayName("★ BM-111 · trong kỳ thi, một người đang giữ cả 6 slot và còn bài xếp hàng → slot vừa trống về người khác đang chờ, dù người ấy nộp sau")
    void mot_nguoi_khong_chiem_het_slot() {
        dangThi(USER_ID, SETTER_ID);
        for (int i = 0; i < SO_SLOT + 2; i++) {
            nop(USER_ID, "dev", i);
        }
        JudgeJobDto dauTien = nhan();
        for (int slot = 1; slot < SO_SLOT; slot++) {
            nhan();
        }
        long nguoiKhac = nop(SETTER_ID, "setter", 0);
        tra(dauTien);

        assertThat(nhan().submissionId()).isEqualTo(nguoiKhac);
    }

    @Test
    @DisplayName("BM-111 · trong kỳ thi, một người nộp một mình vẫn dùng hết 6 slot, theo đúng thứ tự nộp")
    void nop_mot_minh_van_dung_het_slot() {
        dangThi(USER_ID);
        List<Long> daNop = new ArrayList<>();
        List<Long> daNhan = new ArrayList<>();
        for (int i = 0; i < SO_SLOT; i++) {
            daNop.add(nop(USER_ID, "dev", i));
        }
        for (int slot = 0; slot < SO_SLOT; slot++) {
            daNhan.add(nhan().submissionId());
        }

        assertThat(daNhan).isEqualTo(daNop);
    }

    @Test
    @DisplayName("★ BM-111 · bài chấm lại không vượt bài trực tiếp, dù vào hàng trước và chủ của nó đang giữ ít slot hơn")
    void cham_lai_khong_vuot_bai_truc_tiep() {
        long baiCu = nop(SETTER_ID, "setter", 0);
        tra(nhan());
        nop(USER_ID, "dev", 1);
        nhan();
        chamLai.dayVaoHangDoi(List.of(baiCu));
        long trucTiep = nop(USER_ID, "dev", 2);

        assertThat(nhan().submissionId()).isEqualTo(trucTiep);
        assertThat(nhan().submissionId()).isEqualTo(baiCu);
    }

    @Test
    @DisplayName("★ BM-111 · hai người đều đang giữ slot → bài của người giữ ít hơn được nhận trước, dù nộp sau")
    void cung_giu_slot_thi_nguoi_giu_it_hon_duoc_truoc() {
        nop(USER_ID, "dev", 1);
        nop(USER_ID, "dev", 2);
        nop(SETTER_ID, "setter", 1);
        nhan();
        nhan();
        nhan();
        long cuaNguoiGiuHai = nop(USER_ID, "dev", 3);
        long cuaNguoiGiuMot = nop(SETTER_ID, "setter", 2);

        assertThat(nhan().submissionId()).isEqualTo(cuaNguoiGiuMot);
        assertThat(nhan().submissionId()).isEqualTo(cuaNguoiGiuHai);
    }

    @Test
    @DisplayName("BM-111 · hai người đang giữ số slot bằng nhau → ai nộp trước được nhận trước")
    void bang_slot_thi_ai_nop_truoc_duoc_truoc() {
        nop(USER_ID, "dev", 1);
        nop(SETTER_ID, "setter", 1);
        nhan();
        nhan();
        long nopTruoc = nop(SETTER_ID, "setter", 2);
        long nopSau = nop(USER_ID, "dev", 2);

        assertThat(nhan().submissionId()).isEqualTo(nopTruoc);
        assertThat(nhan().submissionId()).isEqualTo(nopSau);
    }

    @Test
    @DisplayName("★ BM-111 · lượt nhận thứ hai chạy khi lượt đầu chưa commit → không lấy cùng một bài, không sót bài nào")
    void hai_luot_nhan_song_song() throws Exception {
        List<Long> daNop = List.of(nop(USER_ID, "dev", 1), nop(USER_ID, "dev", 2),
                nop(SETTER_ID, "setter", 1));

        assertThat(nhanSongSongRoiNhanNot()).containsExactlyInAnyOrderElementsOf(daNop);
    }

    @Test
    @DisplayName("★ BM-111 · như ca trên, khi chủ của mọi bài chờ đều đang giữ slot")
    void hai_luot_nhan_song_song_khi_chu_bai_dang_giu_slot() throws Exception {
        nop(USER_ID, "dev", 1);
        nhan();
        List<Long> daNop = List.of(nop(USER_ID, "dev", 2), nop(USER_ID, "dev", 3),
                nop(USER_ID, "dev", 4));

        assertThat(nhanSongSongRoiNhanNot()).containsExactlyInAnyOrderElementsOf(daNop);
    }

    @Test
    @DisplayName("BM-111 · kết nối của đường chấm tắt JIT → lượt nhận bài không chậm đi khi hàng đợi dài hơn mười nghìn bài")
    void duong_cham_tat_jit() {
        assertThat(ketNoiCham.sql("SHOW jit").query(String.class).single())
                .as("chi phí ước tính của câu nhận bài tăng theo số bài chờ; quá jit_above_cost thì mỗi lượt nhận mất thêm khoảng 100 ms")
                .isEqualTo("off");
    }

    private List<Long> nhanSongSongRoiNhanNot() throws Exception {
        CountDownLatch luotDauDaNhan = new CountDownLatch(1);
        AtomicBoolean luotHaiDaXong = new AtomicBoolean();
        CompletableFuture<Long> luotDau = CompletableFuture.supplyAsync(() -> {
            DiemHenSql.hen(Thread.currentThread(), CAU_NGAY_SAU_KHI_NHAN, luotDauDaNhan,
                    luotHaiDaXong::get);
            return nhan().submissionId();
        });
        assertThat(luotDauDaNhan.await(DiemHenSql.TRAN_CHO.toSeconds(), TimeUnit.SECONDS))
                .as("lượt đầu không tới điểm hẹn").isTrue();

        List<Long> daNhan = new ArrayList<>(List.of(nhan().submissionId()));
        luotHaiDaXong.set(true);
        daNhan.add(luotDau.get(DiemHenSql.TRAN_CHO.toSeconds(), TimeUnit.SECONDS));
        for (var bai = nhanBai.claim(SLOT); bai.isPresent(); bai = nhanBai.claim(SLOT)) {
            daNhan.add(bai.get().submissionId());
        }
        return daNhan;
    }

    private void dangThi(long... thiSinh) {
        Instant bayGio = Instant.now();
        long kyThi = new DuLieuBang(ctx).kyThi("ICPC", bayGio.minus(Duration.ofHours(1)),
                bayGio.plus(Duration.ofHours(1)), null, true);
        for (long nguoi : thiSinh) {
            contests.dangKy(kyThi, nguoi, bayGio);
        }
    }

    private long nop(long nguoi, String ten, int thu) {
        quenLuotNopVuaRoi(nguoi);
        try (var danhTinh = GiaLapDanhTinh.dongVai(nguoi, ten, Role.USER)) {
            return nopBai.submit(new SubmitSolutionUseCase.Command(PROBLEM_ID, "cpp20", "int main(){return " + thu + ";}"))
                    .submissionId();
        }
    }

    private JudgeJobDto nhan() {
        return nhanBai.claim(SLOT).orElseThrow();
    }

    private void tra(JudgeJobDto job) {
        assertThat(ghiKetQua.record(new JudgeResultDto(job.submissionId(), job.attempt(), Verdict.AC,
                100, 100, null, job.testcases().size(), 23, 8192, null, null, "mac-m1max-host",
                new BigDecimal("1.000"), Instant.now(), List.of()))).isEqualTo(Outcome.RECORDED);
    }
}
