package dev.oj.it;

import dev.oj.contract.Verdict;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MotNgayThiHttpIT extends PhongThiHttpIT {

    private static final String DE = "/api/v1/problems/A-PLUS-B";

    @Test
    @DisplayName("★ NG-03 · trọn một ngày thi bằng tài khoản vừa tạo, email chưa xác minh: đăng ký trước giờ, tới giờ mới thấy đề, nộp sai rồi nộp đúng, lên bảng đúng phút phạt; hết giờ nộp tiếp chỉ là bài luyện, hạng không đổi")
    void ng03_tron_mot_ngay_thi() {
        long nguoi = dangKyTaiKhoan("nguyen-an");
        String token = "Bearer " + login("nguyen-an", "x".repeat(16)).getBody().get("accessToken");
        long id = du.kyThi("ICPC", bayGio.plus(MOT_GIO), bayGio.plus(MOT_GIO.multipliedBy(2)), null, true);

        assertThat(http.post().uri("/api/v1/contests/{id}/register", id).header("Authorization", token)
                .retrieve().toBodilessEntity().getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(xem(DE, token).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        jdbc.sql("UPDATE contests SET starts_at = now() - interval '1 hour' WHERE id = :id").param("id", id).update();
        assertThat(xem(DE, token).getStatusCode()).isEqualTo(HttpStatus.OK);

        for (Verdict verdict : List.of(Verdict.WA, Verdict.AC)) {
            nopDuoc(token, MA);
            cham(mayChamNhan(), verdict, verdict == Verdict.AC ? 100 : 0);
            quenLuotNopVuaRoi(nguoi);
        }
        updater.capNhat(du.doc(id));
        Map<String, Object> trongGio = dongCuaToi(id, token);
        assertThat(trongGio).containsEntry("hang", 1).containsEntry("soBaiDat", 1);
        assertThat((int) trongGio.get("penaltyGiay")).as("thi được một giờ mới giải xong, cộng 20 phút của một lần sai")
                .isBetween(80 * 60, 82 * 60);

        jdbc.sql("UPDATE contests SET ends_at = now() WHERE id = :id").param("id", id).update();
        nopDuoc(token, MA);
        cham(mayChamNhan(), Verdict.WA, 0);
        updater.capNhat(du.doc(id));

        assertThat(kyThiCuaCacBai()).containsExactly(id, id, 0L);
        assertThat(dongCuaToi(id, token)).isEqualTo(trongGio);
        var lichSu = (List<?>) xem(BAI_NOP, token).getBody().get("items");
        assertThat(lichSu.stream().<Object>map(b -> ((Map<?, ?>) b).get("verdict"))).containsExactly("WA", "AC", "WA");
    }

    private long dangKyTaiKhoan(String ten) {
        var res = goi(http.post().uri("/api/v1/auth/register").body(Map.of("handle", ten, "email", ten + "@oj.test",
                "displayName", "Nguyễn Văn An", "password", "x".repeat(16))));
        assertThat(res.getStatusCode()).as("%s", res.getBody()).isEqualTo(HttpStatus.CREATED);
        return ((Number) res.getBody().get("userId")).longValue();
    }
}
