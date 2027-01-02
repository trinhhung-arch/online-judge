package dev.oj.it;

import dev.oj.contests.application.port.ContestRepository;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DeRiengCuaKyThiHttpIT extends HttpIT {

    private static final String DE = "/api/v1/problems";
    private static final String DE_CUA_KY = "/api/v1/contests/{ky}/problems";
    private static final String MOT_DE_CUA_KY = DE_CUA_KY + "/{de}";

    @Autowired ContestRepository contests;

    private long kyThi(Duration batDauSau) {
        Instant batDau = Instant.now().plus(batDauSau);
        return contests.tao(new ContestRepository.ContestMoi("de-rieng-" + System.nanoTime(),
                "Thi thử", "ICPC", batDau, batDau.plus(Duration.ofHours(3)), null, 20, true, true,
                SETTER_ID));
    }

    private ResponseEntity<Map<String, Object>> gui(HttpMethod cach, String duong, Object than,
                                                    Object... bien) {
        return guiBoi(bearer(SETTER_ID, "setter", Role.SETTER), cach, duong, than, bien);
    }

    private ResponseEntity<Map<String, Object>> guiBoi(String token, HttpMethod cach, String duong,
                                                       Object than, Object... bien) {
        var yeuCau = http.method(cach).uri(duong, bien).header("Authorization", token);
        var kq = goi(than == null ? yeuCau : yeuCau.body(than));
        assertThat(kq.getStatusCode().is2xxSuccessful()).as("%s %s: %s", cach, duong, kq).isTrue();
        return kq;
    }

    private static Map<String, Object> noiDung(String ma) {
        return Map.of("code", ma, "title", "Đề " + ma, "statementMd", "Nội dung đề " + ma);
    }

    private static long soDe(ResponseEntity<Map<String, Object>> kq) {
        return ((Number) kq.getBody().get("problemId")).longValue();
    }

    private long soanRieng(long ky, String ma) {
        return soDe(gui(HttpMethod.POST, DE_CUA_KY + "/new",
                Map.of("de", noiDung(ma), "label", "A", "points", 100), ky));
    }

    private void gan(long ky, long de) {
        gui(HttpMethod.POST, DE_CUA_KY, Map.of("problemId", de, "label", "A", "points", 100), ky);
    }

    private void xuatBan(long de) {
        jdbc.sql("UPDATE problems SET current_testdata_version = 1 WHERE id = :id")
                .param("id", de).update();
        gui(HttpMethod.POST, DE + "/{de}/publish", null, de);
    }

    private void go(long ky, long de) {
        gui(HttpMethod.DELETE, MOT_DE_CUA_KY, null, ky, de);
    }

    private String trangThai(long de) {
        return jdbc.sql("SELECT status FROM problems WHERE id = :id").param("id", de)
                .query(String.class).single();
    }

    private boolean khachDocDuoc(String ma) {
        boolean moDuoc = goi(http.get().uri(DE + "/{ma}", ma)).getStatusCode().is2xxSuccessful();
        var danhSach = (List<?>) goi(http.get().uri(DE + "?size=50")).getBody().get("items");
        assertThat(danhSach.stream().anyMatch(d -> ma.equals(((Map<?, ?>) d).get("code"))))
                .as("trang đề và danh sách đề phải nói như nhau về %s", ma).isEqualTo(moDuoc);
        return moDuoc;
    }

    @Test
    @DisplayName("★ TR-02 · gỡ đề soạn riêng đã xuất bản khỏi kỳ thi chưa mở → khách vẫn không đọc được, đề về DRAFT, audit mang tên người gỡ; gắn lại rồi xuất bản lại được")
    void tr02_go_de_soan_rieng() {
        long ky = kyThi(Duration.ofHours(1));
        long de = soanRieng(ky, "RIENG");
        xuatBan(de);
        assertThat(khachDocDuoc("RIENG")).isFalse();

        go(ky, de);

        assertThat(khachDocDuoc("RIENG")).isFalse();
        assertThat(trangThai(de)).isEqualTo("DRAFT");
        assertThat(jdbc.sql("""
                SELECT actor_id FROM audit_log
                 WHERE action = 'PROBLEM_STATUS_CHANGED' AND entity_id = :de
                   AND detail ->> 'status' = 'DRAFT'
                """).param("de", de).query(Long.class).list()).containsExactly(SETTER_ID);

        gan(ky, de);
        xuatBan(de);
        assertThat(trangThai(de)).isEqualTo("PUBLISHED");
        assertThat(khachDocDuoc("RIENG")).isFalse();
    }

    @Test
    @DisplayName("★ không đưa được đề riêng về bản nháp thì cũng không gỡ: đề còn nguyên trong kỳ thi và vẫn kín")
    void hong_giua_chung_thi_khong_go() {
        long ky = kyThi(Duration.ofHours(1));
        long de = soanRieng(ky, "DO-DANG");
        xuatBan(de);

        jdbc.sql("ALTER TABLE problems ADD CONSTRAINT tam_cam_nhap CHECK (status <> 'DRAFT') NOT VALID")
                .update();
        try {
            assertThat(goi(http.delete().uri(MOT_DE_CUA_KY, ky, de)
                    .header("Authorization", bearer(SETTER_ID, "setter", Role.SETTER)))
                    .getStatusCode().isError()).isTrue();
        } finally {
            jdbc.sql("ALTER TABLE problems DROP CONSTRAINT tam_cam_nhap").update();
        }

        assertThat(contests.deCua(ky)).hasSize(1);
        assertThat(khachDocDuoc("DO-DANG")).isFalse();
    }

    @Test
    @DisplayName("★ TR-01 · bản nháp soạn ở kho rồi mới đưa vào kỳ thi cũng là đề riêng: xuất bản thì vẫn kín, gỡ xuống rồi gỡ khỏi kỳ thi cũng vẫn kín")
    void tr01_ban_nhap_dua_vao_ky_thi() {
        long ky = kyThi(Duration.ofHours(1));
        long de = soDe(gui(HttpMethod.POST, DE, noiDung("NHAP")));
        gan(ky, de);
        xuatBan(de);

        assertThat(khachDocDuoc("NHAP")).isFalse();
        assertThat(contests.deCua(ky)).singleElement()
                .satisfies(d -> assertThat(d.soanRieng()).isTrue());

        gui(HttpMethod.POST, DE + "/{de}/retire", null, de);
        go(ky, de);
        assertThat(trangThai(de)).isEqualTo("DRAFT");
        assertThat(khachDocDuoc("NHAP")).isFalse();
    }

    @Test
    @DisplayName("gỡ đề mượn từ kho → khách đọc lại được như trước khi mượn")
    void go_de_muon() {
        long ky = kyThi(Duration.ofHours(1));
        assertThat(khachDocDuoc("A-PLUS-B")).isTrue();
        gan(ky, PROBLEM_ID);
        assertThat(khachDocDuoc("A-PLUS-B")).isFalse();

        go(ky, PROBLEM_ID);

        assertThat(khachDocDuoc("A-PLUS-B")).isTrue();
    }

    @Test
    @DisplayName("★ đề riêng dùng cho hai kỳ thi nối nhau: gỡ khỏi một kỳ thì kỳ kia không mất đề, gỡ nốt thì về DRAFT; không lúc nào khách đọc được")
    void de_rieng_o_hai_ky_thi() {
        long caSang = kyThi(Duration.ofHours(1));
        long caChieu = kyThi(Duration.ofHours(5));
        long de = soanRieng(caSang, "HAI-CA");
        xuatBan(de);
        gan(caChieu, de);

        go(caSang, de);
        assertThat(trangThai(de)).isEqualTo("PUBLISHED");
        assertThat(khachDocDuoc("HAI-CA")).isFalse();

        go(caChieu, de);
        assertThat(trangThai(de)).isEqualTo("DRAFT");
        assertThat(khachDocDuoc("HAI-CA")).isFalse();
    }

    @Test
    @DisplayName("đề riêng của kỳ thi đã xong thì đã ra kho: kỳ sau mượn rồi gỡ, khách vẫn đọc được")
    void de_rieng_cua_ky_da_xong() {
        long daXong = kyThi(Duration.ofHours(1));
        long de = soanRieng(daXong, "DA-THI");
        xuatBan(de);
        jdbc.sql("""
                UPDATE contests SET starts_at = now() - interval '5 hours',
                                    ends_at = now() - interval '2 hours'
                 WHERE id = :id
                """).param("id", daXong).update();
        assertThat(khachDocDuoc("DA-THI")).isTrue();

        long kySau = kyThi(Duration.ofHours(1));
        gan(kySau, de);
        assertThat(contests.deCua(kySau)).singleElement()
                .satisfies(d -> assertThat(d.soanRieng()).isFalse());
        go(kySau, de);

        assertThat(khachDocDuoc("DA-THI")).isTrue();
    }

    @Test
    @DisplayName("★ ADMIN gắn bản nháp của mình vào kỳ thi của người khác: chủ kỳ thi gỡ ra thì đề vẫn kín")
    void de_cua_admin_trong_ky_thi_nguoi_khac() {
        String admin = bearer(ADMIN_ID, "admin", Role.ADMIN);
        long ky = kyThi(Duration.ofHours(1));
        long de = soDe(guiBoi(admin, HttpMethod.POST, DE, noiDung("CUA-ADMIN")));
        guiBoi(admin, HttpMethod.POST, DE_CUA_KY, Map.of("problemId", de, "label", "A"), ky);
        jdbc.sql("UPDATE problems SET current_testdata_version = 1 WHERE id = :id")
                .param("id", de).update();
        guiBoi(admin, HttpMethod.POST, DE + "/{de}/publish", null, de);

        go(ky, de);

        assertThat(trangThai(de)).isEqualTo("DRAFT");
        assertThat(khachDocDuoc("CUA-ADMIN")).isFalse();
    }
}
