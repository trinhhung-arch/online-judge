package dev.oj.platform.security;

import dev.oj.platform.config.AppPropertiesGia;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtGiaMaoTest {

    private static final Instant BAY_GIO = Instant.parse("2026-08-29T10:00:00Z");
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final String KHOA = AppPropertiesGia.authMacDinh().jwtSecret();
    private static final String PAYLOAD_ADMIN =
            "{\"sub\":3,\"handle\":\"admin\",\"role\":\"ADMIN\",\"exp\":99999999999}";

    private static JwtService luc(Instant t) {
        return new JwtService(AppPropertiesGia.macDinh(), Clock.fixed(t, ZoneOffset.UTC));
    }

    private static String b64(String s) {
        return B64.encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] hmac(String thuatToan, String khoa, String duLieu) {
        try {
            Mac mac = Mac.getInstance(thuatToan);
            mac.init(new SecretKeySpec(khoa.getBytes(StandardCharsets.UTF_8), thuatToan));
            return mac.doFinal(duLieu.getBytes(StandardCharsets.US_ASCII));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String kyDung(String headerB64, String payloadB64) {
        String phanDauKy = headerB64 + "." + payloadB64;
        return phanDauKy + "." + B64.encodeToString(hmac("HmacSHA256", KHOA, phanDauKy));
    }

    private static void biTuChoi(String token) {
        assertThatThrownBy(() -> luc(BAY_GIO).doc(token))
                .isInstanceOf(AuthorizationException.class)
                .hasFieldOrPropertyWithValue("code", "auth.token_khong_hop_le");
    }

    @Test
    @DisplayName("mốc so sánh: token tự ký đúng cách bằng đúng khoá thì đọc được — để mọi ca dưới hỏng vì đúng một thứ")
    void moc_so_sanh() {
        assertThat(luc(BAY_GIO).doc(kyDung(Jwt.HEADER_B64, b64(PAYLOAD_ADMIN))).id()).isEqualTo(3L);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-22 · header lạ đều bị loại KỂ CẢ khi chữ ký HMAC đúng khoá — không trường nào của header được tin")
    @ValueSource(strings = {
            "{\"alg\":\"RS256\",\"typ\":\"JWT\"}",
            "{\"alg\":\"ES256\",\"typ\":\"JWT\"}",
            "{\"alg\":\"PS256\",\"typ\":\"JWT\"}",
            "{\"alg\":\"HS384\",\"typ\":\"JWT\"}",
            "{\"alg\":\"hs256\",\"typ\":\"JWT\"}",
            "{\"alg\":\"None\",\"typ\":\"JWT\"}",
            "{\"alg\":\"NONE\",\"typ\":\"JWT\"}",
            "{\"alg\":\"\",\"typ\":\"JWT\"}",
            "{\"typ\":\"JWT\",\"alg\":\"HS256\"}",
            "{ \"alg\":\"HS256\", \"typ\":\"JWT\" }",
            "{\"alg\":\"HS256\"}",
            "{\"alg\":\"HS256\",\"typ\":\"JWT\",\"kid\":\"../../../../dev/null\"}",
            "{\"alg\":\"HS256\",\"typ\":\"JWT\",\"kid\":\"x' UNION SELECT 'khoa'--\"}",
            "{\"alg\":\"HS256\",\"typ\":\"JWT\",\"jku\":\"https://ke-tan-cong.test/jwks.json\"}",
            "{\"alg\":\"HS256\",\"typ\":\"JWT\",\"x5u\":\"https://ke-tan-cong.test/x.pem\"}",
            "{\"alg\":\"HS256\",\"typ\":\"JWT\",\"jwk\":{\"kty\":\"oct\",\"k\":\"AAAA\"}}",
            "{\"alg\":\"HS256\",\"typ\":\"JWT\",\"crit\":[\"b64\"],\"b64\":false}",
            "{\"alg\":\"HS256\",\"alg\":\"none\",\"typ\":\"JWT\"}",
            "{\"alg\":\"dir\",\"enc\":\"A256GCM\"}"})
    void header_la(String header) {
        biTuChoi(kyDung(b64(header), b64(PAYLOAD_ADMIN)));
    }

    @Test
    @DisplayName("★ BM-23 · chữ ký cắt ngắn, kéo dài, rỗng, toàn số 0, ký bằng thuật toán khác → từ chối")
    void chu_ky_gia() {
        String phanDauKy = Jwt.HEADER_B64 + "." + b64(PAYLOAD_ADMIN);
        byte[] dung = hmac("HmacSHA256", KHOA, phanDauKy);

        for (int doDai : new int[]{1, 8, 16, 31, 33, 64}) {
            biTuChoi(phanDauKy + "." + B64.encodeToString(Arrays.copyOf(dung, doDai)));
        }
        biTuChoi(phanDauKy + ".");
        biTuChoi(phanDauKy);
        biTuChoi(phanDauKy + "." + B64.encodeToString(new byte[32]));
        biTuChoi(phanDauKy + "." + B64.encodeToString(hmac("HmacSHA512", KHOA, phanDauKy)));
        biTuChoi(phanDauKy + "." + B64.encodeToString(hmac("HmacSHA1", KHOA, phanDauKy)));
    }

    @Test
    @DisplayName("★ BM-23 · khoá rỗng, khoá mặc định hay gặp, khoá lệch một ký tự → từ chối")
    void khoa_doan() {
        String phanDauKy = Jwt.HEADER_B64 + "." + b64(PAYLOAD_ADMIN);
        for (String khoa : new String[]{" ", "secret", "changeme", "your-256-bit-secret",
                "x".repeat(32), KHOA.substring(1), KHOA + "k", KHOA.toUpperCase()}) {
            biTuChoi(phanDauKy + "." + B64.encodeToString(hmac("HmacSHA256", khoa, phanDauKy)));
        }
    }

    @Test
    @DisplayName("★ BM-23 · ghép chữ ký của token này với payload của token khác (cùng khoá, cùng header) → từ chối")
    void ghep_chu_ky() {
        String cuaDev = luc(BAY_GIO).phat(new CurrentUser(1L, "dev", Role.USER));
        String cuaAdmin = luc(BAY_GIO).phat(new CurrentUser(3L, "admin", Role.ADMIN));
        String[] dev = cuaDev.split("\\.");
        String[] admin = cuaAdmin.split("\\.");

        biTuChoi(admin[0] + "." + admin[1] + "." + dev[2]);
        biTuChoi(dev[0] + "." + dev[1] + "." + admin[2]);
    }

    @ParameterizedTest(name = "[{index}] ''{0}''")
    @DisplayName("★ BM-24 · chèn ký tự thừa vào token đúng (khoảng trắng, xuống dòng, NUL, dấu bằng, dấu chấm) → từ chối")
    @ValueSource(strings = {" ", "\n", "\r\n", "\t", "\0", ".", "..", "\u200B", "#", "?", "\""})
    void ky_tu_thua(String thua) {
        String tot = luc(BAY_GIO).phat(new CurrentUser(1L, "dev", Role.USER));

        biTuChoi(thua + tot);
        biTuChoi(tot + thua);
        biTuChoi(tot.replaceFirst("\\.", "." + thua));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-25 · payload lệch khuôn dù chữ ký đúng → 401, không bao giờ thành một người dùng có quyền")
    @ValueSource(strings = {
            "{}", "[]", "\"admin\"", "1", "",
            "{\"sub\":0,\"handle\":\"admin\",\"role\":\"ADMIN\",\"exp\":99999999999}",
            "{\"sub\":-3,\"handle\":\"admin\",\"role\":\"ADMIN\",\"exp\":99999999999}",
            "{\"sub\":3,\"handle\":\"admin\",\"role\":\"ROOT\",\"exp\":99999999999}",
            "{\"sub\":3,\"handle\":\"admin\",\"role\":\"\",\"exp\":99999999999}",
            "{\"sub\":3,\"handle\":\"admin\",\"role\":null,\"exp\":99999999999}",
            "{\"sub\":3,\"handle\":\"admin\",\"role\":[\"ADMIN\"],\"exp\":99999999999}",
            "{\"sub\":3,\"handle\":\"admin\",\"exp\":99999999999}",
            "{\"handle\":\"admin\",\"role\":\"ADMIN\",\"exp\":99999999999}",
            "{\"sub\":3,\"handle\":\"admin\",\"role\":\"ADMIN\",\"exp\":99999999999,\"daQuaHaiLop\":true}",
            "{\"sub\":99999999999999999999,\"handle\":\"admin\",\"role\":\"ADMIN\",\"exp\":99999999999}",
            "{\"sub\":3,\"handle\":\"admin\",\"role\":\"ADMIN\",\"exp\":99999999999"})
    void payload_lech(String payload) {
        assertThatThrownBy(() -> luc(BAY_GIO).doc(kyDung(Jwt.HEADER_B64, b64(payload))))
                .isInstanceOf(AuthorizationException.class);
    }

    @Test
    @DisplayName("★ BM-26 · token không có hạn hoặc hạn âm không phải token vĩnh viễn → từ chối")
    void khong_co_han() {
        for (String han : new String[]{"", ",\"exp\":0", ",\"exp\":-1"}) {
            String token = kyDung(Jwt.HEADER_B64,
                    b64("{\"sub\":3,\"handle\":\"admin\",\"role\":\"ADMIN\"" + han + "}"));
            assertThatThrownBy(() -> luc(BAY_GIO).doc(token)).as("hạn '%s'", han)
                    .isInstanceOf(AuthorizationException.class);
        }
    }

    @Test
    @DisplayName("★ BM-26 · đúng giây hết hạn còn dùng được, 1 giây sau thì không — sai một giây ở đây là sai trần 15 phút")
    void bien_het_han() {
        String token = luc(BAY_GIO).phat(new CurrentUser(1L, "dev", Role.USER));
        Instant han = BAY_GIO.plus(Duration.ofMinutes(15));

        assertThat(luc(han).doc(token).id()).isEqualTo(1L);
        assertThatThrownBy(() -> luc(han.plusSeconds(1)).doc(token))
                .hasFieldOrPropertyWithValue("code", "auth.token_het_han");
    }

    @Test
    @DisplayName("BM-24 · token đúng 4096 ký tự còn được xét, 4097 ký tự bị chặn ở cửa — cả hai đều 401, không 500")
    void bien_do_dai() {
        String dau = Jwt.HEADER_B64 + ".";
        for (int doDai : new int[]{4096, 4097, 1_000_000}) {
            biTuChoi(dau + "A".repeat(doDai - dau.length() - 2) + ".B");
        }
    }
}
