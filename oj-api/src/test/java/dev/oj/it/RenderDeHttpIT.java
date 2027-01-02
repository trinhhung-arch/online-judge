package dev.oj.it;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class RenderDeHttpIT extends SoanDeHttpIT {

    @Autowired
    @Qualifier("appTransactionManager")
    PlatformTransactionManager giaoDich;

    @BeforeEach
    void khoBanRenderTrong() {
        jdbc.sql("DELETE FROM rendered_statements").update();
    }

    private Map<String, Object> deCoNoiDung(String code, String deBai) {
        var than = thanDe(code);
        than.put("statementMd", deBai);
        return than;
    }

    private void moBan(String code, String deBai) {
        long id = taoDe(deCoNoiDung(code, deBai));
        coBoTest(id);
        doiTrangThai(id, "publish");
    }

    private String html(String code) {
        return (String) moDe(code).get("statementHtml");
    }

    private List<String> banDaRender(String danhDau) {
        return jdbc.sql("""
                SELECT concat_ws(' ', statement_hash, renderer_version, rendered_at) FROM rendered_statements
                 WHERE html LIKE '%' || :danhDau || '%' ORDER BY rendered_at
                """).param("danhDau", danhDau).query(String.class).list();
    }

    @Test
    @DisplayName("★ RB-07 · chưa ai mở thì chưa render; từ lần mở thứ hai, trang lấy bản đã lưu trong kho chứ không render lại")
    void rb07_mo_hai_lan() {
        moBan("RB-07", "Đếm **rb-07-lan-mo**.");
        assertThat(banDaRender("rb-07-lan-mo")).isEmpty();
        assertThat(html("RB-07")).contains("<strong>rb-07-lan-mo</strong>");

        jdbc.sql("UPDATE rendered_statements SET html = html || '<i>từ kho</i>'").update();

        assertThat(html("RB-07")).contains("<strong>rb-07-lan-mo</strong>").endsWith("<i>từ kho</i>");
    }

    @Test
    @DisplayName("★ RB-08 · hai đề cùng nội dung dùng chung một bản render; sửa một đề không đụng tới đề kia")
    void rb08_hai_de_cung_noi_dung() {
        moBan("RB-08-A", "Chung **rb-08-chung**.");
        moBan("RB-08-B", "Chung **rb-08-chung**.");
        assertThat(html("RB-08-A")).isEqualTo(html("RB-08-B"));
        assertThat(banDaRender("rb-08-chung")).hasSize(1);

        long idA = jdbc.sql("SELECT id FROM problems WHERE code = 'RB-08-A'").query(Long.class).single();
        assertThat(sua(idA, chuDe(), deCoNoiDung("RB-08-A", "Riêng.")).getStatusCode().value()).isEqualTo(204);

        assertThat(html("RB-08-A")).contains("Riêng.").doesNotContain("rb-08-chung");
        assertThat(html("RB-08-B")).contains("<strong>rb-08-chung</strong>");
    }

    @Test
    @DisplayName("★ RB-09 · sửa đề rồi sửa lại như cũ → thấy lại đúng bản cũ, không render thêm lần nữa")
    void rb09_sua_roi_sua_lai() {
        moBan("RB-09", "Bản một **rb-09-goc**.");
        long id = jdbc.sql("SELECT id FROM problems WHERE code = 'RB-09'").query(Long.class).single();
        String goc = html("RB-09");
        var daRender = banDaRender("rb-09-goc");

        sua(id, chuDe(), deCoNoiDung("RB-09", "Bản hai."));
        assertThat(html("RB-09")).isNotEqualTo(goc);
        sua(id, chuDe(), deCoNoiDung("RB-09", "Bản một **rb-09-goc**."));

        assertThat(html("RB-09")).isEqualTo(goc);
        assertThat(banDaRender("rb-09-goc")).isEqualTo(daRender);
    }

    @Test
    @DisplayName("★ RB-10 · tám người cùng mở một đề chưa ai mở, cả tám đều render xong rồi mới ghi kho → ai cũng thấy đủ nội dung, trong kho còn một bản")
    void rb10_mo_cung_luc() {
        moBan("RB-10", "Cùng mở **rb-10-tam-nguoi**.");

        List<String> ketQua;
        try (var luong = Executors.newVirtualThreadPerTaskExecutor()) {
            var dangMo = new TransactionTemplate(giaoDich).execute(t -> {
                jdbc.sql("LOCK TABLE rendered_statements IN SHARE MODE").update();
                var tamNguoi = IntStream.range(0, 8)
                        .mapToObj(i -> CompletableFuture.supplyAsync(() -> html("RB-10"), luong)).toList();
                DiemHenSql.cho(() -> dangChoGhiKho() == 8);
                return tamNguoi;
            });
            ketQua = dangMo.stream().map(CompletableFuture::join).distinct().toList();
        }

        assertThat(ketQua).singleElement().asString().contains("<strong>rb-10-tam-nguoi</strong>");
        assertThat(banDaRender("rb-10-tam-nguoi")).hasSize(1);
    }

    @Test
    @DisplayName("★ RB-11 · trang đề công khai chỉ có đúng các trường đã công bố — không có chủ đề, trạng thái, epsilon hay phiên bản bộ test")
    void rb11_truong_cong_khai() {
        moBan("RB-11", "Nội dung.");

        assertThat(moDe("RB-11")).containsOnlyKeys("problemId", "code", "title", "statement", "statementHtml",
                "timeLimitMs", "memoryLimitKb", "checkerType", "scoringMode", "feedbackLevel", "acceptsSubmissions");
    }

    private int dangChoGhiKho() {
        return jdbc.sql("""
                SELECT count(*) FROM pg_locks
                 WHERE relation = 'rendered_statements'::regclass AND NOT granted
                """).query(Integer.class).single();
    }
}
