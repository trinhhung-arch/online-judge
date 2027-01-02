package dev.oj.it;

import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Hai nơi cùng sửa một đề: không ai đè mất bản của người khác. */
class SuaDeAnToanIT extends DeDaXuatBanHttpIT {

    @Test
    @DisplayName("★ SETTER khác sửa đề của người ta → 404 và không có gì đổi, kể cả khi đoán đúng dấu của bản đang lưu")
    void setter_khac() {
        nopBai();
        String nguoiKhac = bearer(USER_ID, "dev", Role.SETTER);

        assertThat(luu(nguoiKhac, voi("timeLimitMs", 3000)).getStatusCode().value()).isEqualTo(404);
        assertThat(banDangLuu(chuDe())).containsEntry("timeLimitMs", 1000);
        assertThat(phienBanDangDung()).isEqualTo(1);
    }

    @Test
    @DisplayName("★ hai người mở cùng một bản: người lưu sau bị từ chối, bản của người trước còn nguyên; mở lại rồi lưu thì được")
    void hai_nguoi_cung_sua() {
        String admin = bearer(ADMIN_ID, "admin", Role.ADMIN);
        Map<String, Object> banCuaChu = voi("statementMd", "Chủ đề sửa");
        Map<String, Object> banCuaAdmin = banDangLuu(admin);
        banCuaAdmin.put("timeLimitMs", 3000);

        assertThat(luu(chuDe(), banCuaChu).getStatusCode().value()).isEqualTo(204);
        assertThat(luu(admin, banCuaAdmin)).returns(409, r -> r.getStatusCode().value())
                .satisfies(r -> assertThat(r.getBody()).containsEntry("code", "problem.da_bi_sua_noi_khac"));

        assertThat(soLuotSuaTrongNhatKy()).as("lượt bị từ chối không để lại dấu trong nhật ký").isEqualTo(1);

        Map<String, Object> moLai = banDangLuu(admin);
        assertThat(moLai).containsEntry("statementMd", "Chủ đề sửa").containsEntry("timeLimitMs", 1000);
        moLai.put("timeLimitMs", 3000);
        assertThat(luu(admin, moLai).getStatusCode().value()).isEqualTo(204);
    }

    @Test
    @DisplayName("★ máy chủ đã lưu mà câu trả lời rớt giữa đường, bấm lưu lại y nguyên → vẫn được, không báo nhầm có người khác sửa")
    void luu_lai_sau_khi_rot_mang() {
        nopBai();
        Map<String, Object> than = voi("timeLimitMs", 3000);

        assertThat(luu(chuDe(), than).getStatusCode().value()).isEqualTo(204);
        var lanHai = luu(chuDe(), than);

        assertThat(lanHai.getStatusCode().value()).isEqualTo(204);
        assertThat(lanHai.getHeaders().getFirst("X-Revision")).isEqualTo(banDangLuu(chuDe()).get("revision"));
        assertThat(phienBanDangDung()).as("không sinh thêm phiên bản").isEqualTo(2);
    }

    @RepeatedTest(5)
    @DisplayName("★ hai người bấm lưu đúng cùng lúc: đúng một người vào được")
    void bam_luu_cung_luc() {
        String admin = bearer(ADMIN_ID, "admin", Role.ADMIN);
        Map<String, Object> cuaChu = voi("statementMd", "Chủ đề sửa");
        Map<String, Object> cuaAdmin = voi("statementMd", "Quản trị sửa");
        var vach = new CyclicBarrier(2);

        var a = CompletableFuture.supplyAsync(() -> luuSauVach(vach, chuDe(), cuaChu));
        var b = CompletableFuture.supplyAsync(() -> luuSauVach(vach, admin, cuaAdmin));

        assertThat(List.of(a.join(), b.join())).containsExactlyInAnyOrder(204, 409);
    }

    @Test
    @DisplayName("lưu nhiều lần liền bằng dấu vừa nhận, có gỡ và xuất bản lại ở giữa → lần nào cũng vào")
    void luu_lien_tiep() {
        Map<String, Object> than = banDangLuu(chuDe());
        for (String chu : List.of("một", "hai", "ba")) {
            than.put("statementMd", chu);
            var traLoi = luu(chuDe(), than);
            assertThat(traLoi.getStatusCode().value()).isEqualTo(204);
            than.put("revision", traLoi.getHeaders().getFirst("X-Revision"));
            for (String buoc : List.of("retire", "publish")) {
                goi(http.post().uri("/api/v1/problems/{id}/{buoc}", de, buoc).header("Authorization", chuDe()));
            }
        }
        assertThat(banDangLuu(chuDe())).containsEntry("statementMd", "ba")
                .containsEntry("revision", than.get("revision"));
    }

    private int luuSauVach(CyclicBarrier vach, String token, Map<String, Object> than) {
        try {
            vach.await(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return luu(token, than).getStatusCode().value();
    }

    private int soLuotSuaTrongNhatKy() {
        return jdbc.sql("""
                SELECT count(*) FROM audit_log WHERE action = 'PROBLEM_UPDATED' AND entity_id = :de
                """).param("de", de).query(Integer.class).single();
    }
}
