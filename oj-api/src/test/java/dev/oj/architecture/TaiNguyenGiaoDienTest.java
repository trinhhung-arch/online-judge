package dev.oj.architecture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TaiNguyenGiaoDienTest {

    private static final Path STATIC = Path.of("src", "main", "resources", "static");
    private static final Path VENDOR = STATIC.resolve("vendor");

    private static final Set<String> HOST_CHO_PHEP = Set.of("challenges.cloudflare.com");

    private static final Pattern URL_TUYET_DOI = Pattern.compile("[\"'`(]\\s*https?://([A-Za-z0-9.-]+)");
    private static final Pattern IMPORT = Pattern.compile(
            "\\b(?:import|from)\\s*\\(?\\s*[\"'`]((?:https?:)?//[^\"'`]+|\\.{0,2}/[^\"'`]+)[\"'`]");

    @Test
    @DisplayName("★ HTML/JS/CSS của ta không trỏ ra host nào ngoài danh sách cho phép")
    void khong_host_ngoai() throws IOException {
        List<String> vi = new ArrayList<>();
        for (Path f : tep(STATIC, ".html", ".js", ".css")) {
            if (f.startsWith(VENDOR)) {
                continue;
            }
            Matcher m = URL_TUYET_DOI.matcher(Files.readString(f));
            while (m.find()) {
                if (!HOST_CHO_PHEP.contains(m.group(1))) {
                    vi.add(STATIC.relativize(f) + " → " + m.group(1));
                }
            }
        }
        assertThat(vi).as("nạp mã từ host ngoài là trao localStorage (access token) cho host ấy")
                .isEmpty();
    }

    @Test
    @DisplayName("★ module trong vendor chỉ import tệp có thật ở /vendor/ — không đường nào vòng ra CDN")
    void vendor_chi_import_noi_bo() throws IOException {
        List<String> vi = new ArrayList<>();
        for (Path f : tep(VENDOR, ".js")) {
            Matcher m = IMPORT.matcher(Files.readString(f));
            while (m.find()) {
                String dich = m.group(1);
                if (!dich.startsWith("/vendor/") || !Files.exists(STATIC.resolve(dich.substring(1)))) {
                    vi.add(VENDOR.relativize(f) + " → " + dich);
                }
            }
        }
        assertThat(tep(VENDOR, ".js")).as("không có file vendor nào thì luật này không đo gì")
                .hasSizeGreaterThan(20);
        assertThat(vi).isEmpty();
    }

    @Test
    @DisplayName("★ SM-22 · mỗi gói trong vendor đúng một bản — hai bản @codemirror/state là trình soạn mã không dựng được")
    void vendor_moi_goi_mot_ban() throws IOException {
        List<String> goi = tep(VENDOR, "").stream()
                .map(f -> VENDOR.relativize(f).toString().replace('\\', '/'))
                .filter(f -> f.matches(".*@\\d.*"))
                .map(f -> f.replaceFirst("(@\\d[^/]*)/.*", "$1")).distinct().toList();

        assertThat(goi).hasSizeGreaterThan(20);
        assertThat(goi.stream().map(g -> g.replaceFirst("^[^/]+/", "").replaceFirst("@\\d.*", "")))
                .doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("★ static/vendor/SHA256SUMS khớp TỪNG file — sửa vendor mà không ghi lại là đỏ")
    void vendor_khop_sha256() throws Exception {
        Map<String, String> ghi = new TreeMap<>();
        for (String dong : Files.readAllLines(VENDOR.resolve("SHA256SUMS"))) {
            if (!dong.isBlank() && !dong.startsWith("#")) {
                String[] p = dong.trim().split("\\s+", 2);
                ghi.put(p[1], p[0]);
            }
        }
        Map<String, String> that = new TreeMap<>();
        for (Path f : tep(VENDOR, "")) {
            if (!f.getFileName().toString().equals("SHA256SUMS")) {
                that.put(VENDOR.relativize(f).toString().replace('\\', '/'), sha256(f));
            }
        }
        assertThat(that).as("thêm/bớt/sửa file vendor thì phải cập nhật SHA256SUMS").isEqualTo(ghi);
    }

    @Test
    @DisplayName("★ CSP: script-src chỉ 'self' + Turnstile, không còn jsdelivr ở đâu")
    void csp_khong_mo_cdn() throws IOException {
        String yml = Files.readString(Path.of("src", "main", "resources", "application.yml"));
        Matcher m = Pattern.compile("content-security-policy: >-\\n((?: {6}.*\\n)+)").matcher(yml);
        assertThat(m.find()).as("không tìm thấy khối content-security-policy").isTrue();
        String csp = m.group(1);

        assertThat(csp).contains("script-src 'self' https://challenges.cloudflare.com;")
                .doesNotContain("jsdelivr").doesNotContain("'unsafe-inline';\n      script")
                .contains("font-src 'self';").contains("style-src 'self';");
    }

    @Test
    @DisplayName("★ đúng MỘT phép gán innerHTML, ở problem.js, gán statementHtml do server render")
    void mot_inner_html_duy_nhat() throws IOException {
        Pattern gan = Pattern.compile("\\.(innerHTML|outerHTML)\\s*\\+?=|insertAdjacentHTML\\s*\\(");
        List<String> co = new ArrayList<>();
        for (Path f : tep(STATIC.resolve("js"), ".js")) {
            String[] dong = boChuThich(Files.readString(f)).split("\n");
            for (String d : dong) {
                if (gan.matcher(d).find()) {
                    co.add(f.getFileName() + ": " + d.trim());
                }
            }
        }
        assertThat(co).containsExactly("problem.js: khung.innerHTML = de.statementHtml;");
    }

    @Test
    @DisplayName("★ BM-78 · mọi liên kết và chuyển trang đều bắt đầu bằng một đường nội bộ viết sẵn, tham số nào cũng qua encodeURIComponent — dữ liệu người lạ không thành javascript: hay tên miền khác")
    void chuyen_trang_chi_toi_duong_noi_bo() throws IOException {
        Pattern gan = Pattern.compile("(?:\\.href\\s*=|location\\.(?:assign|replace)\\()\\s*([^;]+);");
        Set<String> ngoaiLe = Set.of("khung.js: href", "testdata.js: url", "login.js: tiepTuc()",
                "problem.js: `/submission.html?id=${kq.submissionId}`");
        List<String> tatCa = new ArrayList<>();
        for (Path f : tep(STATIC.resolve("js"), ".js")) {
            for (Matcher m = gan.matcher(boChuThich(Files.readString(f))); m.find(); ) {
                tatCa.add(f.getFileName() + ": " + m.group(1).trim());
            }
        }
        assertThat(tatCa).hasSizeGreaterThan(15).containsAll(ngoaiLe);
        assertThat(tatCa).filteredOn(d -> !ngoaiLe.contains(d)).allMatch(d -> d.matches(
                "\\S+: (?:'/[^/'][^']*'|'/'|`/[^/`$](?:[^`$]|\\$\\{encodeURIComponent\\([^`]*?\\)})*`)"));
    }

    @Test
    @DisplayName("★ BM-79 · giao diện không dùng API biến chuỗi thành mã, không cookie, không postMessage, không EventSource (nó bắt đặt token trên URL)")
    void khong_api_bien_chuoi_thanh_ma() throws IOException {
        Pattern cam = Pattern.compile("\\beval\\s*\\(|new\\s+Function|document\\.write|document\\.cookie|postMessage|"
                + "window\\.open|EventSource|insertAdjacentHTML|createContextualFragment|DOMParser|srcdoc|"
                + "set(?:Timeout|Interval)\\(\\s*['\"`]|setAttribute\\(\\s*['\"`]on|[?&](?:access_)?token=");
        for (Path f : tep(STATIC.resolve("js"), ".js")) {
            assertThat(boChuThich(Files.readString(f))).as(f.getFileName().toString()).doesNotContainPattern(cam);
        }
    }

    @Test
    @DisplayName("★ BM-79 · trang HTML không có script viết liền, không thuộc tính on…, không javascript:, không base, không iframe — CSP chặn chúng, nên có là trang hỏng")
    void html_khong_script_viet_lien() throws IOException {
        List<Path> trang = tep(STATIC, ".html");
        assertThat(trang).hasSizeGreaterThan(9);
        for (Path f : trang) {
            assertThat(Files.readString(f)).as(f.getFileName().toString())
                    .doesNotContainPattern("(?i)<script(?![^>]*\\ssrc=)[^>]*>")
                    .doesNotContainPattern("(?i)<[^>]+\\son[a-z]+\\s*=")
                    .doesNotContainPattern("(?i)javascript:|<base\\b|<iframe\\b|<object\\b|<embed\\b|http-equiv");
        }
    }

    private static List<Path> tep(Path goc, String... duoi) throws IOException {
        try (Stream<Path> s = Files.walk(goc)) {
            return s.filter(Files::isRegularFile)
                    .filter(p -> duoi.length == 1 && duoi[0].isEmpty()
                            || Stream.of(duoi).anyMatch(d -> p.toString().endsWith(d)))
                    .sorted().toList();
        }
    }

    private static String sha256(Path f) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f)));
    }

    private static String boChuThich(String ma) {
        return ma.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
    }
}
