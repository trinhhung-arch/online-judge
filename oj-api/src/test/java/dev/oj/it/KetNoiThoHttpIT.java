package dev.oj.it;

import dev.oj.contract.JudgeEndpoints;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

class KetNoiThoHttpIT extends HttpIT {

    private static final String CHEN = "GET " + JudgeEndpoints.TESTDATA + "/chen HTTP/1.1\r\nHost: x\r\n\r\n";

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-103 · chen một request thứ hai vào giữa thân (Content-Length và Transfer-Encoding cãi nhau, viết lạ) → server trả đúng MỘT phản hồi rồi đóng, không phục vụ request bị chen")
    @ValueSource(strings = {
            "Content-Length: 5\r\nTransfer-Encoding: chunked",
            "Transfer-Encoding: chunked\r\nContent-Length: 5",
            "Transfer-Encoding: xchunked", "Transfer-Encoding : chunked", "Transfer-Encoding: chunked, identity",
            "Transfer-Encoding: identity, chunked", "Transfer-Encoding: \u000Bchunked", "Transfer-Encoding:\r\n chunked",
            "Transfer-Encoding: chunked\r\nTransfer-Encoding: x",
            "Content-Length: 5\r\nContent-Length: 0", "Content-Length: 5, 0", "Content-Length: +5",
            "Content-Length: -1", "Content-Length: 0x5", "Content-Length: 5 5", "Content-Length: 99999999999999999999"})
    void chen_request(String tieuDe) throws IOException {
        String ra = guiByte("POST /api/v1/auth/login HTTP/1.1\r\nHost: x\r\nContent-Type: application/json\r\n"
                + tieuDe + "\r\n\r\n0\r\n\r\n" + CHEN);

        assertThat(ra.split("HTTP/1\\.1 \\d{3}", -1).length - 1).as("số phản hồi trong:\n%s", ra).isEqualTo(1);
        assertThat(ra).matches("(?s)HTTP/1\\.1 (4\\d\\d|501) .*");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-103 · đòi nâng cấp kết nối (h2c, websocket) để thoát khỏi luật chặn đường dẫn của proxy → không bao giờ 101")
    @ValueSource(strings = {"Upgrade: h2c\r\nConnection: Upgrade, HTTP2-Settings\r\nHTTP2-Settings: AAMAAABkAAQAAP__",
            "Upgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ=="})
    void nang_cap_ket_noi(String tieuDe) throws IOException {
        assertThat(guiByte("GET /api/v1/status HTTP/1.1\r\nHost: x\r\n" + tieuDe + "\r\n\r\n")).startsWith("HTTP/1.1 200");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-121 · dấu % hỏng trong tham số → 400 kèm mã lỗi, không phải 500")
    @ValueSource(strings = {"/api/v1/problems?tag=%", "/api/v1/problems?tag=%zz", "/api/v1/problems?tag=dp&cursor=%4",
            "/api/v1/contests?cursor=%%"})
    void phan_tram_hong(String duong) throws IOException {
        assertThat(guiByte("GET " + duong + " HTTP/1.1\r\nHost: x\r\nConnection: close\r\n\r\n"))
                .startsWith("HTTP/1.1 400").contains("\"code\":\"request.invalid_parameter\"");
    }

    @Test
    @DisplayName("★ BM-104 · hai request nối tiếp trên CÙNG một kết nối: request đầu mang token ADMIN, request sau không mang gì → request sau vẫn là khách")
    void danh_tinh_khong_dinh_lai_ket_noi() throws IOException {
        String ra = guiByte("GET /api/v1/me HTTP/1.1\r\nHost: x\r\nAuthorization: " + bearer(ADMIN_ID, "admin", Role.ADMIN)
                + "\r\n\r\nGET /api/v1/me HTTP/1.1\r\nHost: x\r\n\r\n");

        assertThat(ra).startsWith("HTTP/1.1 200").contains("\"handle\":\"admin\"").containsOnlyOnce("HTTP/1.1 401");
    }

    @Test
    @DisplayName("★ BM-105 · 600 lượt /me chen nhau của ba người và khách → không ai nhận hồ sơ của người khác, khách không thành ai")
    void danh_tinh_khong_lan_giua_cac_luong() throws Exception {
        var nguoi = List.of("dev", "setter", "admin", "khach");
        List<Callable<String>> viec = new ArrayList<>();
        for (int i = 0; i < 600; i++) {
            String ten = nguoi.get(i % nguoi.size());
            String[] token = ten.equals("khach") ? new String[0] : new String[]{"Authorization", "Bearer " + tokenCua(ten)};
            viec.add(() -> {
                var res = guiTho("GET", "/api/v1/me", null, token);
                return res.statusCode() == (token.length == 0 ? 401 : 200)
                        && (token.length == 0 || res.body().contains("\"handle\":\"" + ten + "\""))
                        || res.statusCode() == 429 ? "" : ten + " nhận " + res.statusCode() + " " + res.body();
            });
        }
        try (var ex = Executors.newFixedThreadPool(24)) {
            for (Future<String> f : ex.invokeAll(viec)) {
                assertThat(f.get()).isEmpty();
            }
        }
    }

    @Test
    @DisplayName("★ BM-102 · một máy mở 250 kết nối, mỗi kết nối gửi dở phần header rồi im (slowloris) → người khác vẫn được trả lời ngay")
    void header_nho_giot_khong_lam_dung_api() throws IOException {
        List<Socket> giu = new ArrayList<>();
        try {
            for (int i = 0; i < 250; i++) {
                Socket s = new Socket("localhost", port);
                s.getOutputStream().write("GET /api/v1/status HTTP/1.1\r\nHost: x\r\nX-A: ".getBytes(StandardCharsets.US_ASCII));
                giu.add(s);
            }
            assertThat(guiTho("GET", "/api/v1/status", null).statusCode()).isEqualTo(200);
        } finally {
            for (Socket s : giu) {
                s.close();
            }
        }
    }

    private String guiByte(String tho) throws IOException {
        try (Socket s = new Socket("localhost", port)) {
            s.setSoTimeout(1_500);
            s.getOutputStream().write(tho.getBytes(StandardCharsets.ISO_8859_1));
            s.getOutputStream().flush();
            var ra = new StringBuilder();
            byte[] dem = new byte[8192];
            try {
                for (int n; (n = s.getInputStream().read(dem)) > 0; ) {
                    ra.append(new String(dem, 0, n, StandardCharsets.UTF_8));
                }
            } catch (SocketTimeoutException hetHan) {
                return ra.toString();
            }
            return ra.toString();
        }
    }
}
