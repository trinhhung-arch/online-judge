package dev.oj.it;

import dev.oj.contract.Verdict;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class NhieuThiSinhHttpIT extends PhongThiHttpIT {

    @Test
    @DisplayName("★ CG-03 · đang đóng băng: thí sinh vẫn thấy ngay verdict bài của chính mình, còn bảng chỉ hiện một bài đang chờ; người khác không mở được bài ấy")
    void cg03_dong_bang_van_thay_verdict_cua_minh() {
        long id = dangThi("ICPC", bayGio.minusSeconds(60), List.of(USER_ID));
        long bai = nopDuoc(bearerDev(), MA);
        cham(mayChamNhan(), Verdict.AC, 100);
        updater.capNhat(du.doc(id));
        du.nhipDongBang(500, bayGio).nhip();

        assertThat(xem(BAI_NOP + "/" + bai, bearerDev()).getBody()).containsEntry("verdict", "AC");
        assertThat(dongCuaToi(id, bearerDev())).containsEntry("tongDiem", 0).containsEntry("soBaiChoSauFreeze", 1);
        assertThat(xem(BAI_NOP + "/" + bai, the(du.nguoi("doi-thu"), jwtService)).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("★ CG-04 · chưa có máy chấm nào: bài vẫn được nhận; máy chấm lên thì ai nộp trước được chấm trước")
    void cg04_nop_truoc_cham_truoc() {
        List<Long> nguoi = du.nhieuNguoi(5);
        dangThi("ICPC", null, nguoi);
        List<Long> theoThuTuNop = nguoi.reversed().stream().map(u -> nopDuoc(the(u, jwtService), MA)).toList();

        List<Long> theoThuTuCham = new ArrayList<>();
        for (int i = 0; i < nguoi.size(); i++) {
            theoThuTuCham.add(mayChamNhan().submissionId());
        }
        assertThat(theoThuTuCham).isEqualTo(theoThuTuNop);
    }

    @Test
    @DisplayName("★ CG-05 · hai thí sinh nộp giống nhau từng byte: cả hai được nhận và chấm riêng, người này không thấy bài người kia")
    void cg05_hai_bai_giong_het_nhau() {
        List<Long> nguoi = du.nhieuNguoi(2);
        dangThi("ICPC", null, nguoi);
        List<String> token = nguoi.stream().map(u -> the(u, jwtService)).toList();
        List<Long> bai = token.stream().map(t -> nopDuoc(t, MA)).toList();
        cham(mayChamNhan(), Verdict.AC, 100);
        cham(mayChamNhan(), Verdict.TLE, 0);

        for (int i = 0; i < 2; i++) {
            assertThat(xem(BAI_NOP + "/" + bai.get(i), token.get(i)).getBody())
                    .containsEntry("verdict", i == 0 ? "AC" : "TLE");
            assertThat(xem(BAI_NOP + "/" + bai.get(1 - i), token.get(i)).getStatusCode())
                    .isEqualTo(HttpStatus.NOT_FOUND);
        }
    }

    @Test
    @DisplayName("★ NN-01 · 30 thí sinh cùng bấm nộp trong một khoảnh khắc: cả 30 được nhận, mỗi người đúng một bài trong kỳ thi, không bài nào sót, bảng đủ 30 người")
    void nn01_ca_phong_cung_nop() throws Exception {
        List<Long> nguoi = du.nhieuNguoi(30);
        long id = dangThi("ICPC", null, nguoi);
        var chot = new CountDownLatch(1);
        try (var phong = Executors.newVirtualThreadPerTaskExecutor()) {
            var hen = nguoi.stream().map(u -> phong.submit(() -> {
                chot.await();
                return nopDuoc(the(u, jwtService), MA + "//" + u);
            })).toList();
            chot.countDown();
            for (var h : hen) {
                h.get(30, TimeUnit.SECONDS);
            }
        }
        assertThat(jdbc.sql("SELECT user_id FROM submissions WHERE contest_id = :c").param("c", id)
                .query(Long.class).list()).containsExactlyInAnyOrderElementsOf(nguoi);

        for (int i = 0; i < nguoi.size(); i++) {
            cham(mayChamNhan(), Verdict.AC, 100);
        }
        updater.capNhat(du.doc(id));
        assertThat((List<?>) xem("/api/v1/contests/" + id + "/standings", bearerDev()).getBody().get("top"))
                .hasSize(30);
    }
}
