package dev.oj.it;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KetNoiChamHttpIT extends HttpIT {

    @Test
    @DisplayName("★ BM-102 · 300 request gửi thân chậm cùng lúc → request khác vẫn được trả lời trong 5 giây")
    void than_nho_giot_khong_lam_dung_api() throws Exception {
        List<Socket> giu = new ArrayList<>();
        try (HttpClient nguoiKhac = HttpClient.newHttpClient()) {
            for (int i = 0; i < 300; i++) {
                giu.add(moRoiIm());
            }
            Thread.sleep(500);
            var yeuCau = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/status"))
                    .timeout(Duration.ofSeconds(5)).build();

            assertThat(nguoiKhac.send(yeuCau, HttpResponse.BodyHandlers.ofString()).statusCode())
                    .as("429 cũng là được trả lời: cả test dùng chung một IP nên có thể chạm trần mỗi IP")
                    .isIn(200, 429);
        } finally {
            for (Socket s : giu) {
                s.close();
            }
        }
    }

    private Socket moRoiIm() throws IOException {
        Socket s = new Socket("localhost", port);
        s.getOutputStream().write(("POST /api/v1/auth/login HTTP/1.1\r\nHost: x\r\nContent-Type: application/json\r\n"
                + "Content-Length: 1000\r\n\r\n{").getBytes(StandardCharsets.US_ASCII));
        s.getOutputStream().flush();
        return s;
    }
}
