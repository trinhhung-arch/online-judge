package dev.oj.it;

import dev.oj.contract.JudgeEndpoints;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InternalQuaTunnelHttpIT extends HttpIT {

    private static final List<String> BIEN_THE = List.of(
            JudgeEndpoints.BASE + "/claim",
            "/" + JudgeEndpoints.BASE + "/claim",
            "/." + JudgeEndpoints.BASE + "/claim",
            "/api/v1/../.." + JudgeEndpoints.BASE + "/claim",
            "/internal;x=1/judge/claim",
            "/%2e" + JudgeEndpoints.BASE + "/claim",
            "/api/v1/%2e%2e/%2e%2e" + JudgeEndpoints.BASE + "/claim");

    private static final String SECRET = "x".repeat(32);

    private static final String NOI_DUNG_AN = "TESTCASE-AN-5e1b07 1 2 3\n";

    @Autowired
    KhoTestdataTrongBoNho kho;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    @DisplayName("★★ mọi biến thể đường dẫn: tới được filter (401), và qua Cloudflare thì 404 dù đúng secret")
    void moi_bien_the_qua_cloudflare_deu_404() throws Exception {
        for (String duong : BIEN_THE) {
            assertThat(goi(duong, null, null))
                    .as("%s phải TỚI InternalSecretFilter — không thì ca dưới xanh vô nghĩa", duong)
                    .isEqualTo(401);
            assertThat(goi(duong, SECRET, "CF-Connecting-IP"))
                    .as("%s qua Cloudflare, mang đúng secret", duong)
                    .isEqualTo(404);
        }
    }

    @Test
    @DisplayName("mỗi header Cloudflare tự nó đủ để bị chặn")
    void moi_header_cloudflare_deu_chan() throws Exception {
        for (String dau : List.of("CF-Ray", "CF-Connecting-IP", "CDN-Loop")) {
            assertThat(goi(JudgeEndpoints.BASE + "/claim", SECRET, dau)).as(dau).isEqualTo(404);
        }
    }

    @Test
    @DisplayName("worker — đúng secret, không qua Cloudflare — vẫn qua được filter")
    void worker_van_qua_duoc() throws Exception {
        assertThat(goi(JudgeEndpoints.BASE + "/claim", SECRET, null))
                .as("đã qua filter: controller trả gì cũng được, miễn không phải 401/404")
                .isNotIn(401, 404);
    }

    @Test
    @DisplayName("★★ BM-48 · nội dung testcase ẩn: 26 cách viết đường dẫn × 5 phương thức, kèm cả token ADMIN mà KHÔNG có secret → không bao giờ 2xx, không một byte nội dung")
    void testdata_an_khong_ra_bang_duong_vong() {
        String sha = kho.them(NOI_DUNG_AN);
        String goc = JudgeEndpoints.TESTDATA + "/" + sha;
        String admin = bearer(ADMIN_ID, "admin", Role.ADMIN);
        assertThat(guiTho("GET", goc, null, JudgeEndpoints.SECRET_HEADER, SECRET).body())
                .as("đường thật phải trả nội dung — không thì ca này xanh vô nghĩa").isEqualTo(NOI_DUNG_AN);

        for (String duong : bienTheTestdata(sha)) {
            for (String phuongThuc : List.of("GET", "HEAD", "POST", "PUT", "OPTIONS")) {
                var res = guiTho(phuongThuc, duong, null, "Authorization", admin);
                assertThat(res.body()).as("%s %s", phuongThuc, duong).doesNotContain(NOI_DUNG_AN);
                if (!"OPTIONS".equals(phuongThuc)) {
                    assertThat(res.statusCode()).as("%s %s", phuongThuc, duong).isBetween(400, 499);
                }
            }
        }
    }

    @Test
    @DisplayName("★★ BM-48 · 26 cách viết ấy đi qua Cloudflare với ĐÚNG secret (secret đã lộ) → vẫn không ra nội dung")
    void secret_lo_van_khong_ra_duoc_qua_tunnel() {
        String sha = kho.them(NOI_DUNG_AN);
        for (String duong : bienTheTestdata(sha)) {
            var res = guiTho("GET", duong, null, JudgeEndpoints.SECRET_HEADER, SECRET, "CF-Ray", "8c0ffee");

            assertThat(res.statusCode()).as(duong).isBetween(400, 499);
            assertThat(res.body()).as(duong).doesNotContain(NOI_DUNG_AN);
        }
    }

    @Test
    @DisplayName("★ BM-49 · secret gần đúng (thiếu, thừa, đổi hoa thường, có khoảng trắng, nằm ở query hoặc Authorization) → 401")
    void secret_gan_dung() {
        String claim = JudgeEndpoints.BASE + "/claim";
        for (String gan : List.of("x", "x".repeat(31), "x".repeat(33), "X".repeat(32), "x".repeat(31) + "y",
                "x".repeat(16) + " " + "x".repeat(16), "null", "0")) {
            assertThat(guiTho("POST", claim, "{}", JudgeEndpoints.SECRET_HEADER, gan,
                    "Content-Type", "application/json").statusCode()).as("'%s'", gan).isEqualTo(401);
        }
        assertThat(guiTho("POST", claim + "?" + JudgeEndpoints.SECRET_HEADER + "=" + SECRET, "{}",
                "Content-Type", "application/json").statusCode()).isEqualTo(401);
        assertThat(guiTho("POST", claim, "{}", "Authorization", "Bearer " + SECRET,
                "Content-Type", "application/json").statusCode()).isEqualTo(401);
        assertThat(guiTho("POST", claim, "{}", JudgeEndpoints.SECRET_HEADER, "sai",
                JudgeEndpoints.SECRET_HEADER, SECRET, "Content-Type", "application/json").statusCode())
                .as("hai header: chỉ cái đầu được xét").isEqualTo(401);
    }

    private static List<String> bienTheTestdata(String sha) {
        String goc = JudgeEndpoints.TESTDATA + "/" + sha;
        return List.of(goc, "/" + goc, goc + "/", goc + ";x=1", goc + ".json", goc + "%20", goc + "%00", goc + "?x=1",
                goc.toUpperCase(), goc.replace("/internal", "/Internal"), goc.replace("/internal", "/%69nternal"),
                goc.replace("/internal", "/internal;a=b"), goc.replace("/judge", "//judge"),
                goc.replace("/judge", "/./judge"), goc.replace("/judge", "/;/judge"), goc.replace("/judge", "/%6audge"),
                goc.replace("/judge/", "%2fjudge%2f"), goc.replace("/judge", "%5cjudge"),
                goc.replace("/testdata", "/claim/../testdata"), goc.replace("/testdata", "/claim/%2e%2e/testdata"),
                "/api/v1/.." + "/.." + goc, "/api/v1/..;/..;" + goc, "/api/v1/%2e%2e;/%2e%2e;" + goc,
                "/js/../" + goc, "/index.html/.." + goc, "/actuator/.." + goc);
    }

    private int goi(String duong, String secret, String dauCloudflare)
            throws IOException, InterruptedException {
        var yeuCau = HttpRequest.newBuilder(URI.create("http://localhost:" + port + duong))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"));
        if (secret != null) {
            yeuCau.header(JudgeEndpoints.SECRET_HEADER, secret);
        }
        if (dauCloudflare != null) {
            yeuCau.header(dauCloudflare, "203.0.113.7");
        }
        return client.send(yeuCau.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
