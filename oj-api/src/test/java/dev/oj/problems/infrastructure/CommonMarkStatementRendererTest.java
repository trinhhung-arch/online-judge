package dev.oj.problems.infrastructure;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.util.HtmlUtils;

import java.time.Duration;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class CommonMarkStatementRendererTest {

    private final CommonMarkStatementRenderer renderer = new CommonMarkStatementRenderer();

    @Nested
    @DisplayName("★ Chống XSS")
    class ChongXss {

        @Test
        @DisplayName("thẻ script bị escape thành văn bản, không thành thẻ")
        void the_script_bi_escape() {
            String html = renderer.render("Trước <script>alert(document.cookie)</script> sau");

            assertThat(html).doesNotContain("<script>");
            assertThat(html).contains("&lt;script&gt;");
        }

        @Test
        @DisplayName("mọi lối HTML thô đều bị escape, không chỉ script")
        void moi_the_html_deu_bi_escape() {
            for (String doc : new String[]{
                    "<img src=x onerror=alert(1)>",
                    "<iframe src=\"//ke-tan-cong.test\"></iframe>",
                    "<svg/onload=alert(1)>",
                    "<style>body{display:none}</style>",
                    "<a href=\"#\" onclick=\"alert(1)\">bấm</a>"}) {
                String html = renderer.render(doc);

                assertThat(html)
                        .describedAs("đầu vào: %s — không thẻ mở nào được sống sót", doc)
                        .doesNotContain("<img", "<iframe", "<svg", "<style", "<a ");
                assertThat(html)
                        .describedAs("đầu vào: %s — dấu < phải bị escape", doc)
                        .contains("&lt;");
            }
        }

        @Test
        @DisplayName("★ liên kết javascript: bị vô hiệu hoá — nó không chứa HTML nào cả")
        void lien_ket_javascript_bi_chan() {
            String html = renderer.render("[bấm vào đây](javascript:alert(document.cookie))");

            assertThat(html).doesNotContain("javascript:alert");
        }

        @Test
        @DisplayName("liên kết http và https bình thường thì giữ nguyên")
        void lien_ket_binh_thuong_van_chay() {
            String html = renderer.render("[tài liệu](https://vi.wikipedia.org/wiki/Thuật_toán)");

            assertThat(html).contains("https://vi.wikipedia.org");
        }
    }

    @Nested
    @DisplayName("★ BM-20 · Chống XSS — kiểm trên DANH SÁCH CHO PHÉP của thẻ, thuộc tính và giao thức")
    class ChiTheAnToan {

        private static final Pattern THE = Pattern.compile("</?([A-Za-z][A-Za-z0-9]*)([^>]*)>");
        private static final Pattern THUOC_TINH = Pattern.compile("([^\\s=/]+)\\s*=\\s*\"([^\"]*)\"");
        private static final Pattern GIAO_THUC = Pattern.compile("^([A-Za-z][A-Za-z0-9+.-]*):.*", Pattern.DOTALL);
        private static final Set<String> THE_CHO_PHEP = Set.of("p", "a", "img", "em", "strong", "code",
                "pre", "ul", "ol", "li", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6", "hr", "br",
                "table", "thead", "tbody", "tr", "th", "td");
        private static final Set<String> THUOC_TINH_CHO_PHEP =
                Set.of("href", "src", "alt", "title", "class", "start", "align", "rel");
        private static final Set<String> GIAO_THUC_CHO_PHEP = Set.of("http", "https", "mailto");

        private static String nhuTrinhDuyetDoc(String url) {
            return url.replaceAll("[\\t\\n\\r]", "").replaceFirst("^[\\x00-\\x20]+", "");
        }

        private void chiConTheAnToan(String markdown) {
            String html = renderer.render(markdown);
            Matcher the = THE.matcher(html);
            while (the.find()) {
                assertThat(THE_CHO_PHEP).as("thẻ trong %s", html).contains(the.group(1));
                Matcher tt = THUOC_TINH.matcher(the.group(2));
                while (tt.find()) {
                    assertThat(THUOC_TINH_CHO_PHEP).as("thuộc tính trong %s", html).contains(tt.group(1));
                    Matcher gt = GIAO_THUC.matcher(nhuTrinhDuyetDoc(tt.group(2)));
                    if (Set.of("href", "src").contains(tt.group(1)) && gt.matches()) {
                        assertThat(GIAO_THUC_CHO_PHEP).as("giao thức trong %s", html)
                                .contains(gt.group(1).toLowerCase());
                    }
                }
                assertThat(tt.replaceAll("").replace("/", "").strip())
                        .as("thuộc tính không có dấu nháy trong %s", html).isEmpty();
            }
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @DisplayName("★ mọi cách viết giao thức nguy hiểm (hoa thường, thực thể HTML, khoảng trắng, tham chiếu, ảnh, autolink)")
        @ValueSource(strings = {
                "[x](JaVaScRiPt:alert(1))",
                "[x](javascript&#58;alert(1))",
                "[x](javascript&colon;alert(1))",
                "[x](&#106;avascript:alert(1))",
                "[x](&#x6A;&#x61;vascript:alert(1))",
                "[x](<java\tscript:alert(1)>)",
                "[x](<java&NewLine;script:alert(1)>)",
                "[x](<&#1;javascript:alert(1)>)",
                "[x](< javascript:alert(1)>)",
                "[x](\\javascript:alert(1))",
                "[x](vbscript:msgbox(1))",
                "[x](file:///etc/passwd)",
                "[x](blob:https://a.test/1)",
                "[x](view-source:https://a.test)",
                "[x](javascript://a.test/%0Aalert(1))",
                "![x](javascript:alert(1))",
                "![x](vbscript:msgbox(1))",
                "<javascript:alert(1)>",
                "[x][r]\n\n[r]: javascript:alert(1)",
                "[x][r]\n\n[r]: <javascript:alert(1)> \"t\"",
                "[![a](https://a.test/a.png)](javascript:alert(1))"})
        void giao_thuc_nguy_hiem(String markdown) {
            chiConTheAnToan(markdown);
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @DisplayName("★ thoát khỏi thuộc tính bằng dấu nháy: tiêu đề liên kết, ngôn ngữ khối mã, chữ thay ảnh, URL")
        @ValueSource(strings = {
                "[x](https://a.test 'a\" onmouseover=\"alert(1)')",
                "[x](https://a.test \"a\\\" onmouseover=\\\"alert(1)\")",
                "[x](https://a.test/\"onmouseover=\"alert(1))",
                "![a\" onerror=\"alert(1)](https://a.test/x.png)",
                "![x](https://a.test/x.png 'a\" onerror=\"alert(1)')",
                "```\" onmouseover=\"alert(1)\nma\n```",
                "```html\"><script>alert(1)</script>\nma\n```",
                "`<img src=x onerror=alert(1)>`",
                "    <script>alert(1)</script>",
                "| a |\n|---|\n| <script>alert(1)</script> |",
                "# <img src=x onerror=alert(1)>",
                "[<img src=x onerror=alert(1)>](https://a.test)",
                "<https://a.test/\"onmouseover=\"alert(1)>"})
        void thoat_khoi_thuoc_tinh(String markdown) {
            chiConTheAnToan(markdown);
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @DisplayName("★ HTML thô viết lệch chuẩn: thẻ hở, chú thích, CDATA, hoa thường, giấu trong công thức toán")
        @ValueSource(strings = {
                "<ScRiPt>alert(1)</sCrIpT>",
                "<script\n>alert(1)</script>",
                "<script/x>alert(1)</script>",
                "<<script>alert(1)//<</script>",
                "<img src=x onerror=alert(1)//",
                "<!--><img src=x onerror=alert(1)>-->",
                "<![CDATA[<script>alert(1)</script>]]>",
                "<?php echo 1 ?>",
                "<!DOCTYPE html [<!ENTITY x SYSTEM 'file:///etc/passwd'>]>",
                "<math><mtext><style><img src=x onerror=alert(1)></style></mtext></math>",
                "<form action=https://a.test><input name=password></form>",
                "<base href=https://a.test/>",
                "<meta http-equiv=refresh content='0;url=https://a.test'>",
                "<link rel=stylesheet href=https://a.test/x.css>",
                "$<img src=x onerror=alert(1)>$",
                "$$\\href{javascript:alert(1)}{x}<svg/onload=alert(1)>$$",
                "a<br/onmouseover=alert(1)>b",
                "**<b onclick=alert(1)>x</b>**"})
        void html_tho_lech_chuan(String markdown) {
            chiConTheAnToan(markdown);
        }

        @ParameterizedTest(name = "[{index}] {0} × 60 000")
        @DisplayName("★ BM-21 · đề cố tình bệnh lý (lồng sâu, ngoặc hở) → render xong trong 10 giây, không tràn ngăn xếp")
        @ValueSource(strings = {">", "- ", "[", "![", "*a ", "_a ", "`", "<", "[a](", "**a ", "1) ", "&#",
                "$", "${", "$\\", "$$a ", "1\n", "$$\n= ", "$$\n1\n", "a $$\n$$\n"})
        void de_benh_ly(String mau) {
            assertTimeoutPreemptively(Duration.ofSeconds(10),
                    () -> assertThat(renderer.render(mau.repeat(60_000 / mau.length()))).isNotEmpty());
        }
    }

    @Nested
    @DisplayName("Markdown thường dùng trong đề")
    class MarkdownThuongDung {

        @Test
        @DisplayName("đậm, mã inline, khối mã, danh sách, bảng")
        void cu_phap_co_ban() {
            String html = renderer.render("""
                    **Đầu vào:** một dòng chứa `a b`.

                    ```
                    1 2
                    ```

                    - điểm một
                    - điểm hai

                    | a | b |
                    |---|---|
                    | 1 | 2 |
                    """);

            assertThat(html).contains("<strong>", "<code>", "<pre>", "<ul>", "<table>");
        }

        @Test
        @DisplayName("★ đoạn LaTeX đi qua nguyên vẹn để KaTeX vẽ ở trình duyệt")
        void latex_di_qua_nguyen_ven() {
            String html = renderer.render("Cho $n \\le 10^6$ và $$\\sum_{i=1}^{n} a_i$$");

            assertThat(html).contains("$n \\le 10^6$");
            assertThat(html).contains("\\sum_{i=1}^{n} a_i");
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @DisplayName("★ DD-22 · công thức tới trình duyệt nguyên từng ký tự: Markdown không nuốt dấu gạch chéo, không in nghiêng, không xuống dòng")
        @ValueSource(strings = {
                "$S = \\{1, 2, \\dots, n\\}$",
                "$p\\%$",
                "$a*b*c$",
                "$\\text{dp}_{i}$ và $\\text{dp}_{j}$",
                "$a\\,b$ và $x \\; y$",
                "$\\|v\\|$",
                "$[l, r](x)$ và $a <b> c$",
                "$5\\$ + x_1$ rồi $y_1$",
                "$\\text{giá $x$ đồng}_1$ và $z_1$",
                "$$f(n) = \\begin{cases} 1 & n = 0 \\\\ 2 f(n-1) & n > 0 \\end{cases}$$",
                "$$\nf(n) = \\begin{cases}\n1 & n = 0 \\\\\n2 f(n-1) & n > 0\n\\end{cases}\n$$",
                "$$\nf(x)\n=\n\\sum_{i=1}^{n} a_i\n$$",
                "$$\nS = a_1\n+ a_2\n- a_3\n* a_4\n> 0\n# x\n1. y\n--- z\n$$",
                "$$S\n=\na*b*c\n$$ với $n \\ge 1$",
                "Tổng là $$\nS = \\{a\\}\n$$ với $n \\ge 1$"})
        void cong_thuc_giu_nguyen(String congThuc) {
            String html = renderer.render(congThuc).strip();

            assertThat(HtmlUtils.htmlUnescape(html)).isEqualTo("<p>" + congThuc + "</p>");
        }

        @Test
        @DisplayName("DD-22 · công thức trong tiêu đề, danh sách và bảng cũng nguyên vẹn; đậm, nghiêng quanh nó vẫn chạy")
        void cong_thuc_o_moi_cho() {
            String html = renderer.render("""
                    ## Tập $\\{a\\}$

                    - **đậm** $\\{b\\}$ *nghiêng*

                    | $\\{c\\}$ |
                    |---|
                    | $\\{d\\}$ |
                    """);

            assertThat(html).contains("<h2>Tập $\\{a\\}$</h2>",
                    "<strong>đậm</strong> $\\{b\\}$ <em>nghiêng</em>",
                    "<th>$\\{c\\}$</th>", "<td>$\\{d\\}$</td>");
            assertThat(renderer.render("- $$\n  a\n  =\n  $$\n- hai\n\nTổng:\n$$\nx\n+ y\n$$\n- ba $$\n  z $$\n"))
                    .isEqualTo("""
                            <ul>
                            <li>$$
                            a
                            =
                            $$</li>
                            <li>hai</li>
                            </ul>
                            <p>Tổng:
                            $$
                            x
                            + y
                            $$</p>
                            <ul>
                            <li>ba $$
                            z $$</li>
                            </ul>
                            """);
        }

        @Test
        @DisplayName("DD-22 · dấu $ không phải công thức thì Markdown chạy như cũ: thiếu dấu đóng, nằm trong mã, sang đoạn khác")
        void dau_do_la_khong_phai_cong_thuc() {
            assertThat(renderer.render("Vé 5$, **đậm** và \\*sao\\*"))
                    .isEqualTo("<p>Vé 5$, <strong>đậm</strong> và *sao*</p>\n");
            assertThat(renderer.render("`echo $HOME` và **$x_1$**"))
                    .isEqualTo("<p><code>echo $HOME</code> và <strong>$x_1$</strong></p>\n");
            assertThat(renderer.render("$$ nhé\n\n- một $$\n- hai\n\n# Hết"))
                    .isEqualTo("<p>$$ nhé</p>\n<ul>\n<li>một $$</li>\n<li>hai</li>\n</ul>\n<h1>Hết</h1>\n");
            assertThat(renderer.render("    $$ x\n\n```\n$$\n- *y*\n```"))
                    .isEqualTo("<pre><code>$$ x\n</code></pre>\n<pre><code>$$\n- *y*\n</code></pre>\n");
            assertThat(renderer.render("Vé 5$\n\nTập $\\{a\\}$"))
                    .isEqualTo("<p>Vé 5$</p>\n<p>Tập $\\{a\\}$</p>\n");
        }

        @Test
        @DisplayName("dấu tiếng Việt không bị mã hoá thành entity")
        void tieng_viet_nguyen_ven() {
            String html = renderer.render("Cho hai số nguyên `a` và `b`. In ra tổng của chúng.");

            assertThat(html).contains("Cho hai số nguyên", "In ra tổng của chúng");
        }

        @Test
        @DisplayName("đề rỗng hoặc null không làm nổ")
        void dau_vao_rong() {
            assertThat(renderer.render(null)).isEmpty();
            assertThat(renderer.render("")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Khoá cache")
    class KhoaCache {

        @Test
        @DisplayName("★ version nhắc cả thư viện lẫn cách xử lý toán")
        void version_noi_du_hai_thu() {
            assertThat(renderer.version()).contains("commonmark").contains("katex");
        }

        @Test
        @DisplayName("cùng đầu vào cho cùng đầu ra — điều kiện để cache theo hash có nghĩa")
        void render_on_dinh() {
            String doc = "**A** + *B* = `C`";

            assertThat(renderer.render(doc)).isEqualTo(renderer.render(doc));
        }
    }
}
