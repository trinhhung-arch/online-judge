package dev.oj.it;

import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.port.RejudgeRepository;
import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class TranBaiChoIT extends PhongThiHttpIT {

    private static final int TRAN = 5;
    private static final int TRAN_TRONG_KY_THI = 10;

    @Autowired RejudgeRepository chamLai;
    @Autowired SubmitSolutionUseCase nopBai;

    @AfterEach
    void huyDiemHen() {
        DiemHenSql.huyHet();
    }

    @Test
    @DisplayName("★ FR-SUB-08 · đang có 5 bài chưa chấm xong → bài thứ 6 nhận 429 nói rõ chưa được nhận, không mất lượt 10 giây; một bài có kết quả là nộp lại được ngay")
    void cham_tran_roi_mot_bai_co_ket_qua() {
        nopLien(TRAN, PROBLEM_ID);
        JudgeJobDto dangCham = mayChamNhan();

        biTuChoi(PROBLEM_ID, TRAN);
        assertThat(soBaiDaNop()).isEqualTo(TRAN);

        cham(dangCham, Verdict.WA, 0);
        nopDuoc(bearerDev(), MA);
    }

    @Test
    @DisplayName("★ FR-SUB-08 · một người chạm trần thì người khác vẫn nộp được")
    void nguoi_khac_khong_bi_anh_huong() {
        nopLien(TRAN, PROBLEM_ID);
        biTuChoi(PROBLEM_ID, TRAN);

        nopDuoc(the(SETTER_ID, jwtService), MA);
    }

    @Test
    @DisplayName("★ FR-SUB-08 · trong kỳ thi trần là 10, đếm chung với bài luyện tập: có 5 bài chờ thì đề ngoài kỳ thi bị từ chối, đề thi vẫn nhận tới bài thứ 10")
    void trong_ky_thi_tran_rong_hon() {
        dangThi("ICPC", null, List.of(USER_ID));
        long deLuyenTap = du.de("LUYEN-TAP");
        nopLien(TRAN, PROBLEM_ID);
        biTuChoi(deLuyenTap, TRAN);

        nopLien(TRAN_TRONG_KY_THI - TRAN, PROBLEM_ID);
        biTuChoi(PROBLEM_ID, TRAN_TRONG_KY_THI);
    }

    @Test
    @DisplayName("★ FR-SUB-08 · đang có 1 bài chưa chấm xong và 4 bài đang chờ chấm lại → chỉ tính 1, vẫn nộp được")
    void bai_cham_lai_khong_tinh() {
        nopLien(1, PROBLEM_ID);
        mayChamNhan();
        nopLien(TRAN - 1, PROBLEM_ID);
        List<Long> daCham = chamLienTiep(TRAN - 1);
        assertThat(chamLai.dayVaoHangDoi(daCham)).hasSize(TRAN - 1);

        nopDuoc(bearerDev(), MA);
    }

    @Test
    @DisplayName("★ FR-SUB-08 · bài nộp từ trước còn đang chấm vẫn được tính, dù các bài nộp sau nó đã có kết quả")
    void bai_cu_con_dang_cham_van_tinh() {
        nopLien(1, PROBLEM_ID);
        mayChamNhan();
        nopLien(TRAN - 1, PROBLEM_ID);
        chamLienTiep(TRAN - 1);
        nopLien(TRAN - 1, PROBLEM_ID);

        biTuChoi(PROBLEM_ID, TRAN);
    }

    @Test
    @DisplayName("★ FR-SUB-08 · hai lượt nộp song song khi chỉ còn một chỗ → đúng một bài được nhận")
    void hai_luot_song_song_khong_vuot_tran() throws Exception {
        nopLien(TRAN - 1, PROBLEM_ID);
        CountDownLatch luotDauSapGhi = new CountDownLatch(1);
        CompletableFuture<Long> luotDau = CompletableFuture.supplyAsync(() -> {
            DiemHenSql.hen(Thread.currentThread(), "INSERT INTO submissions", luotDauSapGhi,
                    du::coLuotChoKhoa);
            try (var danhTinh = GiaLapDanhTinh.dongVai(USER_ID, "dev", Role.USER)) {
                return nopThang();
            }
        });
        assertThat(luotDauSapGhi.await(DiemHenSql.TRAN_CHO.toSeconds(), TimeUnit.SECONDS))
                .as("lượt đầu không tới điểm hẹn").isTrue();
        quenLuotNopVuaRoi(USER_ID);

        biTuChoi(PROBLEM_ID, TRAN);

        assertThat(luotDau.get(DiemHenSql.TRAN_CHO.toSeconds(), TimeUnit.SECONDS)).isPositive();
        assertThat(soBaiDaNop()).isEqualTo(TRAN);
    }

    @Test
    @DisplayName("FR-SUB-08 · số câu SQL của một lượt nộp không tăng theo số bài đang chờ")
    void so_cau_sql_khong_tang_theo_so_bai_cho() {
        nopLien(1, PROBLEM_ID);
        int khiMotBaiDangCho = soCauSqlMotLuotNop();
        nopLien(TRAN - 3, PROBLEM_ID);

        assertThat(soCauSqlMotLuotNop()).isEqualTo(khiMotBaiDangCho);
    }

    private void nopLien(int soBai, long de) {
        for (int i = 0; i < soBai; i++) {
            var res = nop(bearerDev(), de, "cpp20", MA);
            assertThat(res.getStatusCode()).as("%s", res.getBody()).isEqualTo(HttpStatus.ACCEPTED);
            quenLuotNopVuaRoi(USER_ID);
        }
    }

    private void biTuChoi(long de, int tran) {
        var res = nop(bearerDev(), de, "cpp20", MA);
        assertThat(res.getStatusCode()).as("%s", res.getBody()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(res.getBody()).containsEntry("code", "submission.qua_nhieu_bai_cho");
        assertThat((String) res.getBody().get("message"))
                .contains("chưa được nhận", "tối đa " + tran + " bài");
        assertThat(res.getHeaders().getFirst("Retry-After")).isNull();
    }

    private List<Long> chamLienTiep(int soBai) {
        List<Long> daCham = new ArrayList<>();
        for (int i = 0; i < soBai; i++) {
            JudgeJobDto job = mayChamNhan();
            cham(job, Verdict.AC, 100);
            daCham.add(job.submissionId());
        }
        return daCham;
    }

    private long nopThang() {
        return nopBai.submit(new SubmitSolutionUseCase.Command(PROBLEM_ID, "cpp20", MA)).submissionId();
    }

    private int soCauSqlMotLuotNop() {
        DemQuery.batDau();
        try {
            nopThang();
            return DemQuery.dem();
        } finally {
            DemQuery.dungDem();
            quenLuotNopVuaRoi(USER_ID);
        }
    }

    private int soBaiDaNop() {
        return jdbc.sql("SELECT count(*) FROM submissions").query(Integer.class).single();
    }
}
