package dev.oj.it;

import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.Sha256;
import dev.oj.contract.Verdict;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.security.JwtService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.net.URI;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MotThiSinhHttpIT extends PhongThiHttpIT {

    @Autowired AppProperties app;

    @Test
    @DisplayName("★ HG-01 · phiên hết hạn giữa giờ thi: nộp → 401 auth.token_het_han, không ghi bài, không mất lượt 10 giây; làm mới phiên là nộp được ngay, bài vẫn thuộc kỳ thi")
    void hg01_phien_het_han_giua_gio() {
        long id = dangThi("ICPC", null, List.of(USER_ID));
        Object lamMoi = login("dev", MAT_KHAU_DEV).getBody().get("refreshToken");
        var dongHoCu = Clock.offset(Clock.systemUTC(), MOT_GIO.negated());

        var hetHan = nop(the(USER_ID, new JwtService(app, dongHoCu)), PROBLEM_ID, "cpp20", MA);
        assertThat(hetHan.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(hetHan.getBody()).containsEntry("code", "auth.token_het_han");
        assertThat(kyThiCuaCacBai()).isEmpty();

        var phien = goi(http.post().uri("/api/v1/auth/refresh").body(Map.of("refreshToken", lamMoi)));
        nopDuoc("Bearer " + phien.getBody().get("accessToken"), MA);
        assertThat(kyThiCuaCacBai()).containsExactly(id);
    }

    @Test
    @DisplayName("★ MP-11 · máy hỏng, đăng nhập sang máy khác: phiên ở máy cũ không bị đá, cả hai đều tự làm mới và dùng tiếp được")
    void mp11_hai_may_hai_phien() {
        List<Object> hai = new ArrayList<>();
        for (int may = 0; may < 2; may++) {
            hai.add(login("dev", MAT_KHAU_DEV).getBody().get("refreshToken"));
            quenLuotDangNhapVuaRoi(USER_ID);
        }
        for (Object lamMoi : hai) {
            var phien = goi(http.post().uri("/api/v1/auth/refresh").body(Map.of("refreshToken", lamMoi)));
            assertThat(phien.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(xem("/api/v1/me", "Bearer " + phien.getBody().get("accessToken")).getBody())
                    .containsEntry("handle", "dev");
        }
    }

    @Test
    @DisplayName("★ CG-01 · lượt 10 giây tính theo người: đổi sang đề khác hay sang máy khác đều không nộp dày hơn được; hết lượt thì nộp tiếp được")
    void cg01_mot_luot_cho_moi_de_moi_may() {
        long id = dangThi("ICPC", null, List.of(USER_ID));
        long deB = du.de("DE-B");
        du.gan(id, deB, "B", 100);
        String mayMot = "Bearer " + tokenCua("dev");

        nopDuoc(mayMot, MA);
        for (String may : List.of(mayMot, bearerDev())) {
            var res = nop(may, deB, "py311", "print(1)");
            assertThat(res.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
            assertThat(res.getHeaders().getFirst("Retry-After")).matches("[1-9]|10");
        }
        quenLuotNopVuaRoi(USER_ID);
        assertThat(nop(bearerDev(), deB, "py311", "print(1)").getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(kyThiCuaCacBai()).containsExactly(id, id);
    }

    @Test
    @DisplayName("★ CG-02 · bài bị từ chối không ăn mất lượt: quá 64 KB một byte, toàn khoảng trắng, ngôn ngữ lạ, ngôn ngữ đang tắt, đề không có thật → đúng mã, rồi nộp được ngay")
    void cg02_bi_tu_choi_khong_mat_luot() {
        String dev = bearerDev();
        for (String ngonNgu : List.of("pascal", "java21")) {
            assertThat(nop(dev, PROBLEM_ID, ngonNgu, MA).getBody())
                    .containsEntry("code", "submission.language_not_available");
        }
        assertThat(nop(dev, PROBLEM_ID, "cpp20", "é".repeat(32_768) + "x").getBody())
                .containsEntry("code", "submission.source_too_large");
        for (String trong : List.of(" \n\t ", "\u3000\u2003")) {
            assertThat(nop(dev, PROBLEM_ID, "cpp20", trong).getBody()).containsEntry("code", "request.invalid");
        }
        assertThat(nop(dev, 999_999, "cpp20", MA).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(kyThiCuaCacBai()).isEmpty();

        nopDuoc(dev, MA);
    }

    @Test
    @DisplayName("★ SM-30 · mã nguồn tới máy chấm nguyên từng byte: xuống dòng Windows, BOM, tab và khoảng trắng cuối, thiếu dòng trống cuối, dấu tiếng Việt hai kiểu gõ, emoji, đúng 65 536 byte")
    void sm30_nguyen_tung_byte() {
        for (String ma : List.of("int main(){\r\n}\r\n", "\uFEFFint main(){}", "\tint main(){}  \t\n\n\n", "print(1)",
                "// \u1EBF e\u0302\u0301 \uD83D\uDE00 \f \u001A", "é".repeat(32_768))) {
            long bai = nopDuoc(bearerDev(), ma);
            JudgeJobDto job = mayChamNhan();
            assertThat(job.submissionId()).isEqualTo(bai);
            assertThat(job.sourceContent()).isEqualTo(ma);
            assertThat(job.sourceSha256()).isEqualTo(Sha256.hexOf(ma));
            cham(job, Verdict.AC, 100);
            quenLuotNopVuaRoi(USER_ID);
        }
    }

    @Test
    @DisplayName("★ CD-30 · IOI: bài được 40/100 thì trang bài nộp ghi đúng 40/100 và bảng cộng 40; nộp lại được 10 điểm không làm mất 40 điểm đã có")
    void cd30_diem_tung_phan() {
        long id = dangThi("IOI", null, List.of(USER_ID));
        for (int diem : List.of(40, 10)) {
            long bai = nopDuoc(bearerDev(), MA);
            cham(mayChamNhan(), Verdict.WA, diem);
            updater.capNhat(du.doc(id));
            quenLuotNopVuaRoi(USER_ID);

            assertThat(xem(BAI_NOP + "/" + bai, bearerDev()).getBody())
                    .containsEntry("verdict", "WA").containsEntry("score", diem).containsEntry("maxScore", 100);
            assertThat(dongCuaToi(id, bearerDev())).containsEntry("tongDiem", 40);
        }
    }

    @Test
    @DisplayName("★ CD-31 · mở cùng một bài nộp trên hai máy: cả hai cùng nhận được verdict")
    void cd31_hai_may_cung_xem() throws Exception {
        long bai = nopDuoc(bearerDev(), MA);
        var duong = URI.create("http://localhost:" + port + BAI_NOP + "/" + bai + "/stream");
        try (var mot = new LuongSse(duong, bearerDev()); var hai = new LuongSse(duong, bearerDev())) {
            for (var may : List.of(mot, hai)) {
                may.awaitLineContaining("QUEUED");
            }
            cham(mayChamNhan(), Verdict.AC, 100);
            for (var may : List.of(mot, hai)) {
                assertThat(may.awaitLineContaining("DONE")).contains("\"verdict\":\"AC\"");
            }
        }
    }

    @Test
    @DisplayName("★ NN-02 · một người thi hai kỳ cùng lúc, mỗi kỳ một đề: bài nộp về đúng kỳ của đề ấy, bảng kỳ này không có điểm của kỳ kia")
    void nn02_hai_ky_thi_cung_luc() {
        long kyMot = dangThi("ICPC", null, List.of(USER_ID));
        long deKyHai = du.de("DE-KY-HAI");
        long kyHai = contests.tao(new ContestRepository.ContestMoi("ky-hai", "Kỳ hai", "ICPC",
                bayGio.minus(MOT_GIO), bayGio.plus(MOT_GIO), null, 20, true, true, ADMIN_ID));
        du.gan(kyHai, deKyHai, "A", 100);
        contests.dangKy(kyHai, USER_ID, bayGio);

        nopDuoc(bearerDev(), MA);
        cham(mayChamNhan(), Verdict.AC, 100);
        quenLuotNopVuaRoi(USER_ID);
        assertThat(nop(bearerDev(), deKyHai, "cpp20", MA).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

        assertThat(kyThiCuaCacBai()).containsExactly(kyMot, kyHai);
        updater.capNhat(du.doc(kyMot));
        updater.capNhat(du.doc(kyHai));
        assertThat(dongCuaToi(kyMot, bearerDev())).containsEntry("tongDiem", 1);
        assertThat(dongCuaToi(kyHai, bearerDev())).isNull();
    }
}
