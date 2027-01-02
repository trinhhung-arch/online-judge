package dev.oj.it;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import dev.oj.identity.domain.MaTotp;
import dev.oj.identity.domain.RefreshTokenSecret;
import dev.oj.platform.config.AppProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

class SessionLifecycleHttpIT extends HttpIT {

    @Autowired AppProperties properties;

    @Nested
    @DisplayName("★ FR-AUTH-02/04 · xoay vòng phiên và thu hồi")
    class Phien {

        @Test
        @DisplayName("★ token cũ gửi lại trong 30 giây được cặp khác; quá 30 giây thì giết cả phiên mới")
        void gui_lai_token_cu_trong_va_qua_an_han() {
            String cu = (String) login("dev", MAT_KHAU_DEV).getBody().get("refreshToken");
            String khongToiNoi = tokenMoi(lamMoi(cu));

            luiLuotDoi(25);
            String moi = tokenMoi(lamMoi(cu));
            assertThat(moi).isNotIn(cu, khongToiNoi);

            luiLuotDoi(5);
            var dungLai = lamMoi(cu);
            assertThat(dungLai.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(dungLai.getBody()).containsEntry("code", "identity.phien_bi_dung_lai");
            assertThat(lamMoi(moi).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("★ đổi mật khẩu thu hồi MỌI phiên, kể cả phiên vừa dùng để đổi")
        void doi_mat_khau_thu_hoi_het() {
            var phien = login("dev", MAT_KHAU_DEV).getBody();

            HttpStatusCode doi = http.post().uri("/api/v1/me/password")
                    .header("Authorization", "Bearer " + phien.get("accessToken"))
                    .body(Map.of("matKhauCu", MAT_KHAU_DEV, "matKhauMoi", "mat-khau-hoan-toan-moi"))
                    .exchange((req, r) -> r.getStatusCode(), false);
            assertThat(doi).isEqualTo(HttpStatus.NO_CONTENT);

            HttpStatusCode lamMoi = http.post().uri("/api/v1/auth/refresh")
                    .body(Map.of("refreshToken", phien.get("refreshToken")))
                    .exchange((req, r) -> r.getStatusCode(), false);
            assertThat(lamMoi).isEqualTo(HttpStatus.UNAUTHORIZED);

            assertThat(login("dev", MAT_KHAU_DEV).getStatusCode())
                    .isEqualTo(HttpStatus.UNAUTHORIZED);

            quenLuotDangNhapVuaRoi(USER_ID);

            var phienMoi = login("dev", "mat-khau-hoan-toan-moi");
            assertThat(phienMoi.getStatusCode()).isEqualTo(HttpStatus.OK);

            assertThat(lamMoi((String) phien.get("refreshToken")).getBody())
                    .as("máy khác còn mở trang cũ: chỉ là hết phiên, không phải token bị trộm")
                    .containsEntry("code", "identity.phien_khong_hop_le");
            assertThat(lamMoi((String) phienMoi.getBody().get("refreshToken")).getStatusCode())
                    .as("phiên mới không bị kéo theo").isEqualTo(HttpStatus.OK);
        }

        @Test
        @DisplayName("★ FR-AUTH-10 · bật xác thực hai lớp thu hồi MỌI phiên có từ trước — chúng chưa qua bước mã")
        void bat_hai_lop_thu_hoi_het() {
            var phien = login("dev", MAT_KHAU_DEV).getBody();
            String token = "Bearer " + phien.get("accessToken");

            String biMat = (String) goi(http.post().uri("/api/v1/me/2fa/bat-dau")
                    .header("Authorization", token)
                    .body(Map.of("password", MAT_KHAU_DEV))).getBody().get("secretBase32");
            var bat = goi(http.post().uri("/api/v1/me/2fa/xac-nhan")
                    .header("Authorization", token)
                    .body(Map.of("ma", MaTotp.luc(biMat, java.time.Instant.now().getEpochSecond()))));
            assertThat(bat.getStatusCode()).isEqualTo(HttpStatus.OK);

            assertThat(lamMoi((String) phien.get("refreshToken")).getStatusCode())
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(login("dev", MAT_KHAU_DEV).getBody()).containsEntry("code", "identity.can_totp");
            assertThat(jdbc.sql("""
                    SELECT detail ->> 'soPhienDaThuHoi' FROM audit_log WHERE action = 'TWO_FACTOR_ENABLED'
                    """).query(String.class).single()).isEqualTo("1");
        }

        @Test
        @DisplayName("đăng xuất thu hồi refresh token, và gọi lại vẫn 204 — idempotent")
        void dang_xuat_idempotent() {
            String token = (String) login("dev", MAT_KHAU_DEV).getBody().get("refreshToken");

            for (int lan = 0; lan < 2; lan++) {
                HttpStatusCode status = http.post().uri("/api/v1/auth/logout")
                        .body(Map.of("refreshToken", token))
                        .exchange((req, r) -> r.getStatusCode(), false);
                assertThat(status).isEqualTo(HttpStatus.NO_CONTENT);
            }
            HttpStatusCode sauKhiDangXuat = http.post().uri("/api/v1/auth/refresh")
                    .body(Map.of("refreshToken", token))
                    .exchange((req, r) -> r.getStatusCode(), false);
            assertThat(sauKhiDangXuat).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("★ cùng một refresh token gửi SONG SONG → lượt nào cũng được phiên, nhưng chỉ MỘT token còn sống")
        void lam_moi_song_song_chi_mot_token_song() throws Exception {
            String cu = (String) login("dev", MAT_KHAU_DEV).getBody().get("refreshToken");
            int soLuot = 8;
            var chot = new CountDownLatch(1);
            List<Future<ResponseEntity<Map<String, Object>>>> hen = new ArrayList<>();
            try (ExecutorService luong = Executors.newFixedThreadPool(soLuot)) {
                for (int i = 0; i < soLuot; i++) {
                    hen.add(luong.submit(() -> {
                        chot.await();
                        return lamMoi(cu);
                    }));
                }
                chot.countDown();
            }

            List<String> bamDaPhat = new ArrayList<>();
            for (var h : hen) {
                bamDaPhat.add(RefreshTokenSecret.bam(tokenMoi(h.get())));
            }
            assertThat(bamDaPhat).doesNotHaveDuplicates();
            assertThat(jdbc.sql("SELECT token_sha256 FROM refresh_tokens WHERE revoked_at IS NULL")
                    .query(String.class).list()).singleElement().isIn(bamDaPhat);
        }

        private String tokenMoi(ResponseEntity<Map<String, Object>> traLoi) {
            assertThat(traLoi.getStatusCode()).isEqualTo(HttpStatus.OK);
            return (String) traLoi.getBody().get("refreshToken");
        }

        /** Như thể mọi lượt đổi token đã xảy ra sớm hơn chừng ấy giây. */
        private void luiLuotDoi(int giay) {
            jdbc.sql("""
                    UPDATE refresh_tokens SET revoked_at = revoked_at - make_interval(secs => :giay)
                    """).param("giay", giay).update();
        }

        private ResponseEntity<Map<String, Object>> lamMoi(String refreshToken) {
            return http.post().uri("/api/v1/auth/refresh")
                    .body(Map.of("refreshToken", refreshToken))
                    .exchange((req, r) -> ResponseEntity.status(r.getStatusCode())
                            .body(r.bodyTo(THAN_JSON)), false);
        }
    }

    @Nested
    @DisplayName("★ FR-AUTH-08 · khoá 5 lần sai / phút / IP")
    class KhoaDangNhap {

        @Test
        @DisplayName("lần thứ 6 trả 429 kèm Retry-After, kể cả khi mật khẩu đúng")
        void khoa_sau_5_lan() {
            for (int i = 0; i < 5; i++) {
                assertThat(login("dev", "sai-mat-khau-roi").getStatusCode())
                        .isEqualTo(HttpStatus.UNAUTHORIZED);
            }

            var lanSau = login("dev", MAT_KHAU_DEV);

            assertThat(lanSau.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
            assertThat(lanSau.getHeaders().getFirst("Retry-After")).isNotNull();
            assertThat(lanSau.getBody()).containsEntry("code", "identity.khoa_tam");
        }

        @Test
        @DisplayName("★ mọi lần thử được ghi lại, nhưng KHÔNG ghi mật khẩu đã thử")
        void ghi_lai_nhung_khong_ghi_mat_khau() {
            login("dev", "mat-khau-bi-mat-cua-toi");

            assertThat(jdbc.sql("SELECT handle_tried FROM login_attempts")
                    .query(String.class).list())
                    .containsExactly("dev");
            assertThat(jdbc.sql("SELECT count(*) FROM login_attempts WHERE NOT succeeded")
                    .query(Integer.class).single()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("★ A9 · vô hiệu hoá tài khoản giữa chừng — khoảng hở đã chấp nhận (FR-AUTH-07)")
    class VoHieuHoaGiuaChung {

        @Test
        @DisplayName("★ refresh bị thu hồi ngay; access token còn dùng được tới khi hết hạn, và hạn đó không quá access-ttl")
        void khoang_ho_co_tran() {
            Map<String, Object> phien = login("dev", MAT_KHAU_DEV).getBody();
            String access = (String) phien.get("accessToken");

            var voHieu = goi(http.post().uri("/api/v1/admin/users/{id}/active", USER_ID)
                    .header("Authorization", "Bearer " + tokenCua("admin"))
                    .body(Map.of("hoatDong", false)));
            assertThat(voHieu.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

            HttpStatusCode lamMoi = http.post().uri("/api/v1/auth/refresh")
                    .body(Map.of("refreshToken", phien.get("refreshToken")))
                    .exchange((req, r) -> r.getStatusCode(), false);
            assertThat(lamMoi).as("không xin được access token mới")
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(login("dev", MAT_KHAU_DEV).getStatusCode())
                    .isEqualTo(HttpStatus.UNAUTHORIZED);

            assertThat(goi(http.post().uri("/api/v1/submissions")
                    .header("Authorization", "Bearer " + access)
                    .body(Map.of("problemId", PROBLEM_ID, "languageCode", "cpp20",
                            "source", "// EXPECT: AC\nint main(){}"))).getStatusCode())
                    .as("khoảng hở đã chấp nhận: JWT không trạng thái, không tra DB mỗi request")
                    .isEqualTo(HttpStatus.ACCEPTED);

            long conLaiGiay = hetHanLuc(access) - java.time.Instant.now().getEpochSecond();
            assertThat(conLaiGiay).as("khoảng hở có trần đúng bằng access-ttl")
                    .isPositive()
                    .isLessThanOrEqualTo(properties.auth().accessTtl().toSeconds());
        }

        private long hetHanLuc(String jwt) {
            String payload = new String(java.util.Base64.getUrlDecoder()
                    .decode(jwt.split("\\.")[1]), java.nio.charset.StandardCharsets.UTF_8);
            var m = java.util.regex.Pattern.compile("\"exp\"\\s*:\\s*(\\d+)").matcher(payload);
            assertThat(m.find()).as("JWT không có exp: %s", payload).isTrue();
            return Long.parseLong(m.group(1));
        }
    }
}
