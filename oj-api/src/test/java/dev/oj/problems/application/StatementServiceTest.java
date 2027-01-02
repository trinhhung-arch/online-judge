package dev.oj.problems.application;

import dev.oj.problems.application.port.RenderedStatementRepository;
import dev.oj.problems.application.port.StatementRenderer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class StatementServiceTest {

    private static final String BAM = StatementService.bam("Cho $n$ số.");

    private final TrinhRenderGia render = new TrinhRenderGia();
    private final CacheGia cache = new CacheGia();
    private final StatementService statements = new StatementService(render, cache);

    @Test
    @DisplayName("★ RB-01 · lần đầu mở đề → render đúng một lần rồi lưu theo hash và phiên bản trình render")
    void rb01_chua_co_thi_render_va_luu() {
        assertThat(statements.html(BAM, "Cho $n$ số.")).isEqualTo("<v1>Cho $n$ số.");

        assertThat(render.soLan).isEqualTo(1);
        assertThat(cache.daLuu).containsExactly(Map.entry(BAM + "/v1", "<v1>Cho $n$ số."));
    }

    @Test
    @DisplayName("★ RB-02 · đã có bản render → trả bản ấy, không render lại, không ghi lại")
    void rb02_co_roi_thi_khong_render() {
        cache.daLuu.put(BAM + "/v1", "<bản đã lưu>");

        assertThat(statements.html(BAM, "Cho $n$ số.")).isEqualTo("<bản đã lưu>");
        assertThat(render.soLan).isZero();
        assertThat(cache.soLanGhi).isZero();
    }

    @Test
    @DisplayName("★ RB-03 · đổi phiên bản trình render → bản cũ không được dùng nữa")
    void rb03_doi_trinh_render() {
        statements.html(BAM, "Cho $n$ số.");
        render.phienBan = "v2";

        assertThat(statements.html(BAM, "Cho $n$ số.")).isEqualTo("<v2>Cho $n$ số.");
        assertThat(cache.daLuu).containsKeys(BAM + "/v1", BAM + "/v2");
    }

    @Test
    @DisplayName("★ RB-04 · đọc cache hỏng → trang đề vẫn ra nội dung đúng")
    void rb04_doc_cache_hong() {
        cache.docHong = true;

        assertThat(statements.html(BAM, "Cho $n$ số.")).isEqualTo("<v1>Cho $n$ số.");
        assertThat(render.soLan).isEqualTo(1);
    }

    @Test
    @DisplayName("★ RB-05 · ghi cache hỏng → trang đề vẫn ra nội dung đúng, lần sau render lại")
    void rb05_ghi_cache_hong() {
        cache.ghiHong = true;

        assertThat(statements.html(BAM, "Cho $n$ số.")).isEqualTo("<v1>Cho $n$ số.");
        assertThat(statements.html(BAM, "Cho $n$ số.")).isEqualTo("<v1>Cho $n$ số.");
        assertThat(render.soLan).isEqualTo(2);
    }

    @Test
    @DisplayName("★ RB-06 · khoá cache là SHA-256 của đúng chuỗi UTF-8: khớp giá trị mẫu, khác nhau từ một khoảng trắng hay một dấu thanh")
    void rb06_bam() {
        assertThat(StatementService.bam("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(StatementService.bam(""))
                .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")
                .isEqualTo(StatementService.bam(null));
        assertThat(StatementService.bam("Đề bài")).isNotEqualTo(StatementService.bam("Đề bài "))
                .isNotEqualTo(StatementService.bam("Đế bài"));
    }

    private static final class TrinhRenderGia implements StatementRenderer {
        private int soLan;
        private String phienBan = "v1";

        @Override
        public String render(String markdown) {
            soLan++;
            return "<" + phienBan + ">" + markdown;
        }

        @Override
        public String version() {
            return phienBan;
        }
    }

    private static final class CacheGia implements RenderedStatementRepository {
        private final Map<String, String> daLuu = new HashMap<>();
        private boolean docHong;
        private boolean ghiHong;
        private int soLanGhi;

        @Override
        public Optional<String> tim(String statementHash, String rendererVersion) {
            if (docHong) {
                throw new IllegalStateException("Postgres không trả lời");
            }
            return Optional.ofNullable(daLuu.get(statementHash + "/" + rendererVersion));
        }

        @Override
        public void luu(String statementHash, String rendererVersion, String html) {
            soLanGhi++;
            if (ghiHong) {
                throw new IllegalStateException("Postgres không trả lời");
            }
            daLuu.put(statementHash + "/" + rendererVersion, html);
        }
    }
}
