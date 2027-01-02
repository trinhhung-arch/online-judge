package dev.oj.it;

import dev.oj.platform.security.Role;
import dev.oj.problems.application.port.TestdataRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

abstract class SoanDeHttpIT extends HttpIT {

    protected static final String DE = "/api/v1/problems";

    protected static final String MANIFEST = "e".repeat(64);

    @Autowired
    protected TestdataRepository testdata;

    protected static Map<String, Object> thanDe(String code) {
        var m = new LinkedHashMap<String, Object>();
        m.put("code", code);
        m.put("title", "Diện tích hình tròn");
        m.put("statementMd", "Cho $r$. In ra **diện tích**.");
        m.put("timeLimitMs", 2500);
        m.put("memoryLimitKb", 524_288);
        m.put("checkerType", "float");
        m.put("checkerEpsilon", new BigDecimal("0.000001"));
        m.put("scoringMode", "ALL_OR_NOTHING");
        m.put("feedbackLevel", "NONE");
        m.put("allowPublicSolutions", true);
        return m;
    }

    protected String chuDe() {
        return bearer(SETTER_ID, "setter", Role.SETTER);
    }

    protected String setterKhac() {
        return bearer(USER_ID, "dev", Role.SETTER);
    }

    protected String admin() {
        return bearer(ADMIN_ID, "admin", Role.ADMIN);
    }

    protected ResponseEntity<Map<String, Object>> gui(HttpMethod phuongThuc, String duong, String token,
                                                      Object than) {
        var yeuCau = http.method(phuongThuc).uri(duong);
        if (token != null) {
            yeuCau.header("Authorization", token);
        }
        return goi(than == null ? yeuCau : yeuCau.body(than));
    }

    protected long taoDe(Map<String, Object> than) {
        var res = gui(HttpMethod.POST, DE, chuDe(), than);
        assertThat(res.getStatusCode()).as("%s", res.getBody()).isEqualTo(HttpStatus.CREATED);
        return ((Number) res.getBody().get("problemId")).longValue();
    }

    protected void coBoTest(long id) {
        testdata.taoPhienBan(id, 1, MANIFEST, 1, 2, SETTER_ID);
        testdata.themTestcase(id, 1, 1, false, "c".repeat(64), "d".repeat(64), 1, 1);
        testdata.kichHoatPhienBan(id, 1);
    }

    protected long deDaXuatBan(String code) {
        long id = taoDe(thanDe(code));
        coBoTest(id);
        doiTrangThai(id, "publish");
        return id;
    }

    protected void doiTrangThai(long id, String viec) {
        assertThat(gui(HttpMethod.POST, DE + "/" + id + "/" + viec, chuDe(), null).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
    }

    protected ResponseEntity<Map<String, Object>> sua(long id, String token, Map<String, Object> than) {
        return gui(HttpMethod.PUT, DE + "/" + id, token, than);
    }

    protected Map<String, Object> moSua(long id) {
        return gui(HttpMethod.GET, DE + "/" + id + "/edit", chuDe(), null).getBody();
    }

    protected Map<String, Object> moDe(String code) {
        return gui(HttpMethod.GET, DE + "/" + code, null, null).getBody();
    }

    protected String dong(long id) {
        return jdbc.sql("SELECT (to_jsonb(p) - 'updated_at')::text FROM problems p WHERE id = :id")
                .param("id", id).query(String.class).single();
    }

    protected int soDe() {
        return jdbc.sql("SELECT count(*) FROM problems").query(Integer.class).single();
    }

    protected List<String> audit() {
        return jdbc.sql("SELECT action || ' ' || entity_id || ' ' || actor_id FROM audit_log ORDER BY id")
                .query(String.class).list();
    }

    @SuppressWarnings("unchecked")
    protected static List<String> maDe(Map<String, Object> trang) {
        return ((List<Map<String, Object>>) trang.get("items")).stream()
                .map(d -> (String) d.get("code")).toList();
    }
}
