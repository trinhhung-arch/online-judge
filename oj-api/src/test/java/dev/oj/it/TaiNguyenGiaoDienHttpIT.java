package dev.oj.it;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TaiNguyenGiaoDienHttpIT extends HttpIT {

    private record TraLoi(int ma, String kieu, String csp, String luuDem) {
    }

    private TraLoi get(String duongDan) {
        return http.get().uri(URI.create("http://localhost:" + port + duongDan))
                .exchange((req, res) -> new TraLoi(res.getStatusCode().value(),
                        res.getHeaders().getFirst(HttpHeaders.CONTENT_TYPE),
                        res.getHeaders().getFirst("Content-Security-Policy"),
                        res.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL)), false);
    }

    @Test
    @DisplayName("module vendor (đường dẫn có @) trả 200 với MIME JavaScript — sai MIME là module không chạy")
    void module_vendor_dung_mime() {
        TraLoi tl = get("/vendor/codemirror-1/@codemirror/view@6.34.1/esm.js");

        assertThat(tl.ma()).isEqualTo(200);
        assertThat(tl.kieu()).contains("javascript");
    }

    @Test
    @DisplayName("★ trang, js, css phải hỏi lại máy chủ mỗi lần — trang mới gặp module cũ trong bộ nhớ đệm là trang trắng")
    void tep_giao_dien_khong_dung_ban_cu() {
        for (String tep : List.of("/", "/contest.html", "/js/api.js", "/css/app.css")) {
            assertThat(get(tep).luuDem()).as(tep).isEqualTo("no-cache");
        }
        assertThat(get("/vendor/codemirror-1/codemirror@6.0.1/esm.js").luuDem())
                .contains("max-age=31536000", "immutable");
    }

    @Test
    @DisplayName("font KaTeX phục vụ từ chính server — font-src 'self' phải đủ")
    void font_katex_tu_chinh_server() {
        assertThat(get("/vendor/npm/katex@0.16.11/dist/fonts/KaTeX_Main-Regular.woff2").ma())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("★ header CSP thật: script-src chỉ 'self' + Turnstile, không còn jsdelivr")
    void csp_that_khong_mo_cdn() {
        String csp = get("/problem.html").csp();

        assertThat(csp).contains("script-src 'self' https://challenges.cloudflare.com;")
                .doesNotContain("jsdelivr");
    }
}
