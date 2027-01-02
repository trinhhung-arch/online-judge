package dev.oj.it;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class LocDeHttpIT extends SoanDeHttpIT {

    @BeforeEach
    void catDeCoSan() {
        jdbc.sql("UPDATE problems SET status = 'RETIRED' WHERE id = :id").param("id", PROBLEM_ID).update();
    }

    private void themDe(int tu, int den) {
        jdbc.sql("""
                INSERT INTO problems (code, title, statement_md, statement_hash, time_limit_ms, memory_limit_kb,
                                      status, owner_id, published_at)
                SELECT 'LD-' || lpad(n::text, 3, '0'), 'Đề ' || n, 'x', repeat('a', 64), 1000, 262144,
                       'PUBLISHED', :chu, now()
                  FROM generate_series(CAST(:tu AS integer), CAST(:den AS integer)) n
                """).param("chu", SETTER_ID).param("tu", tu).param("den", den).update();
    }

    private void baiNop(long nguoi, String maDe, String verdict) {
        jdbc.sql("""
                INSERT INTO source_blobs (sha256, content, byte_size)
                VALUES (repeat('a', 64), 'int main(){}', 12) ON CONFLICT DO NOTHING
                """).update();
        jdbc.sql("""
                INSERT INTO submissions (user_id, problem_id, language_id, source_sha256, source_bytes,
                                         testdata_version, status, attempt, verdict, judged_at)
                SELECT :nguoi, id, 1, repeat('a', 64), 12, 1, 'DONE', 1, :verdict, now()
                  FROM problems WHERE code = :ma
                """).param("nguoi", nguoi).param("verdict", verdict).param("ma", maDe).update();
    }

    private void ganTag(String slug, String... cacMa) {
        jdbc.sql("""
                INSERT INTO problem_tags (problem_id, tag_id)
                SELECT p.id, t.id FROM problems p, tags t WHERE t.slug = :slug AND p.code IN (:ma)
                """).param("slug", slug).param("ma", List.of(cacMa)).update();
    }

    private Map<String, Object> trang(String thamSo, String token) {
        var res = gui(HttpMethod.GET, DE + "?" + thamSo, token, null);
        assertThat(res.getStatusCode().value()).as("%s", res.getBody()).isEqualTo(200);
        return res.getBody();
    }

    private List<List<String>> diHet(String loc, String token, int size) {
        var cacTrang = new ArrayList<List<String>>();
        Object cursor = "";
        while (cursor != null && cacTrang.size() < 20) {
            var trang = trang(loc + "&size=" + size + "&cursor=" + cursor, token);
            cacTrang.add(maDe(trang));
            cursor = trang.get("nextCursor");
        }
        return cacTrang;
    }

    private static List<String> tuTren(int cao, int thap) {
        return IntStream.rangeClosed(thap, cao).map(n -> cao + thap - n)
                .mapToObj("LD-%03d"::formatted).toList();
    }

    @Test
    @DisplayName("★ LD-01 · LD-02 · lọc đã giải và chưa giải bù nhau: chỉ AC của chính người gọi mới tính, WA không tính, AC của người khác không tính")
    void ld01_da_giai() {
        themDe(1, 4);
        baiNop(USER_ID, "LD-001", "WA");
        baiNop(USER_ID, "LD-001", "AC");
        baiNop(USER_ID, "LD-002", "WA");
        baiNop(SETTER_ID, "LD-003", "AC");

        assertThat(maDe(trang("daGiai=true", bearerDev()))).containsExactly("LD-001");
        assertThat(maDe(trang("daGiai=false", bearerDev()))).containsExactly("LD-004", "LD-003", "LD-002");
        assertThat(maDe(trang("daGiai=true", chuDe()))).containsExactly("LD-003");
        assertThat(daGiaiTrongDanhSach(bearerDev())).containsExactly("LD-001");
        assertThat(daGiaiTrongDanhSach(null)).isEmpty();
    }

    @SuppressWarnings("unchecked")
    private List<Object> daGiaiTrongDanhSach(String token) {
        return ((List<Map<String, Object>>) trang("size=50", token).get("items")).stream()
                .filter(d -> Boolean.TRUE.equals(d.get("daGiai"))).map(d -> d.get("code")).toList();
    }

    @Test
    @DisplayName("★ LD-03 · bài AC duy nhất bị chấm lại thành WA → đề rời nhóm đã giải, sang nhóm chưa giải")
    void ld03_ac_thanh_wa() {
        themDe(1, 1);
        baiNop(USER_ID, "LD-001", "AC");
        assertThat(maDe(trang("daGiai=true", bearerDev()))).containsExactly("LD-001");

        jdbc.sql("UPDATE submissions SET verdict = 'WA'").update();

        assertThat(maDe(trang("daGiai=true", bearerDev()))).isEmpty();
        assertThat(maDe(trang("daGiai=false", bearerDev()))).containsExactly("LD-001");
    }

    @Test
    @DisplayName("★ LD-06 · LD-07 · đề mang tag được lọc đúng theo tag; đề mang hai tag hiện ở cả hai và chỉ một lần; tag lạ → danh sách rỗng; tag trống → không lọc")
    void ld06_tag() {
        themDe(1, 4);
        ganTag("dp", "LD-001", "LD-003");
        ganTag("graph", "LD-003", "LD-004");

        assertThat(maDe(trang("tag=dp", null))).containsExactly("LD-003", "LD-001");
        assertThat(maDe(trang("tag=graph", null))).containsExactly("LD-004", "LD-003");
        assertThat(maDe(trang("tag=khong-co", null))).isEmpty();
        assertThat(maDe(trang("tag=", null))).hasSize(4);
        assertThat(maDe(trang("tag= dp ", null))).containsExactly("LD-003", "LD-001");
    }

    @Test
    @DisplayName("★ LD-08 · 45 đề, mỗi trang 20 → 20, 20, 5; mới nhất trước, không trùng, không sót, trang cuối không có con trỏ")
    void ld08_di_het_cac_trang() {
        themDe(1, 45);

        assertThat(diHet("tag=", null, 20))
                .containsExactly(tuTren(45, 26), tuTren(25, 6), tuTren(5, 1));
    }

    @Test
    @DisplayName("★ LD-08 · số đề vừa khít một trang → không có trang trống ở cuối")
    void ld08_vua_khit() {
        themDe(1, 20);

        assertThat(diHet("tag=", null, 20)).containsExactly(tuTren(20, 1));
        assertThat(diHet("tag=", null, 10)).containsExactly(tuTren(20, 11), tuTren(10, 1));
    }

    @ParameterizedTest(name = "size={0} → {1} đề")
    @CsvSource({"'', 20", "1, 1", "0, 1", "-1, 1", "-2147483648, 1", "49, 49", "50, 50", "51, 50", "1000, 50",
            "2147483647, 50"})
    @DisplayName("★ LD-11 · size: bỏ trống → 20, quá lớn → 50, không hay âm → 1; không bao giờ trả cả bảng và không bao giờ lỗi")
    void ld11_size(String size, int soDe) {
        themDe(1, 60);

        assertThat(maDe(trang("size=" + size, null))).hasSize(soDe);
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=abc", "size=1.5", "size=2147483648", "cursor=abc", "cursor=1.5",
            "cursor=9223372036854775808", "daGiai=abc", "daGiai=true"})
    @DisplayName("★ LD-05 · LD-10 · LD-11 · khách gửi tham số sai kiểu, con trỏ hỏng hoặc lọc đã giải → 400")
    void ld10_tham_so_hong(String thamSo) {
        assertThat(guiTho("GET", DE + "?" + thamSo, null).statusCode()).isEqualTo(400);
    }

    @Test
    @DisplayName("★ LD-12 · lọc theo tag cùng với chưa giải rồi lật trang → mỗi trang đủ số đề, các trang ghép lại đúng tập đã lọc")
    void ld12_loc_va_lat_trang() {
        themDe(1, 30);
        ganTag("dp", tuTren(30, 1).stream().filter(ma -> soCua(ma) % 2 == 0).toArray(String[]::new));
        for (int n : new int[]{4, 10, 15, 22}) {
            baiNop(USER_ID, "LD-%03d".formatted(n), "AC");
        }

        var cacTrang = diHet("tag=dp&daGiai=false", bearerDev(), 5);

        assertThat(cacTrang).extracting(List::size).containsExactly(5, 5, 2);
        assertThat(cacTrang.stream().flatMap(List::stream)).containsExactlyElementsOf(tuTren(30, 1).stream()
                .filter(ma -> soCua(ma) % 2 == 0 && !List.of(4, 10, 22).contains(soCua(ma))).toList());
    }

    private static int soCua(String ma) {
        return Integer.parseInt(ma.substring(3));
    }

    @Test
    @DisplayName("★ LD-14 · đề mới xuất bản và đề vừa gỡ giữa hai lần lật trang → trang sau không lặp và không sót đề nào còn mở")
    void ld14_danh_sach_doi_giua_chung() {
        themDe(1, 10);
        var dau = trang("size=4", null);
        assertThat(maDe(dau)).containsExactlyElementsOf(tuTren(10, 7));

        themDe(11, 12);
        jdbc.sql("UPDATE problems SET status = 'RETIRED' WHERE code IN ('LD-007', 'LD-005')").update();
        var sau = trang("size=4&cursor=" + dau.get("nextCursor"), null);

        assertThat(maDe(sau)).containsExactly("LD-006", "LD-004", "LD-003", "LD-002");
        assertThat(maDe(trang("size=4&cursor=" + sau.get("nextCursor"), null))).containsExactly("LD-001");
    }

    @Test
    @DisplayName("★ LD-17 · mỗi dòng của danh sách chỉ có mã, tiêu đề, hai giới hạn và cờ đã giải — không có chủ đề, mức phản hồi hay phiên bản bộ test")
    void ld17_cac_truong_cong_khai() {
        themDe(1, 1);

        assertThat((List<?>) trang("size=1", null).get("items")).singleElement()
                .isEqualTo(Map.of("code", "LD-001", "title", "Đề 1", "timeLimitMs", 1000,
                        "memoryLimitKb", 262_144, "daGiai", false));
    }
}
