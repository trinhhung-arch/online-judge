package dev.oj.it;

import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase;
import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

class QuetRoRiHttpIT extends HttpIT {

    private static final String MOC_NGUON = "MOC_NGUON_9f3c1a";
    private static final String MOC_LOG = "MOC_LOG_9f3c1a";
    private static final String MOC_NHAP = "MOC_NHAP_9f3c1a";
    private static final String MOC_KIN = "MOC_KIN_9f3c1a";
    private static final String MOC_VIEC = "MOC_VIEC_9f3c1a";
    private static final String MOC_NHAT_KY = "MOC_NHAT_KY_9f3c1a";
    private static final String MOC_GOI_TEST = "MOC_GOI_TEST_9f3c1a";
    private static final String IP_NGUOI_KHAC = "203.0.113.77";

    @Autowired SubmitSolutionUseCase submitSolution;
    @Autowired ClaimJudgeJobUseCase claimJudgeJob;
    @Autowired RecordJudgeResultUseCase recordResult;
    @Autowired KhoTestdataTrongBoNho kho;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping bangDuong;

    private long baiCuaDev;
    private Map<String, List<String>> bien;

    @BeforeEach
    void gieoMoc() {
        baiCuaDev = submitSolution.submit(new SubmitSolutionUseCase.Command(
                PROBLEM_ID, "cpp20", "// " + MOC_NGUON + "\nint main(){}")).submissionId();
        int attempt = claimJudgeJob.claim(ClaimRequestDto.single("mac-m1max-host", "arm64"))
                .orElseThrow().attempt();
        recordResult.record(JudgeResultDto.compileError(baiCuaDev, attempt, 100, "mac-m1max-host",
                new BigDecimal("1.000"), Instant.now(), "a.cpp:1: error: " + MOC_LOG));
        jdbc.sql("SELECT manifest_sha256 FROM testdata_versions").query(String.class).list()
                .forEach(sha -> kho.dat(sha, MOC_GOI_TEST.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        long nhap = themDe("MOC-NHAP", MOC_NHAP, "DRAFT");
        long kin = themDe("MOC-KIN", MOC_KIN, "PUBLISHED");
        long kyThi = jdbc.sql("""
                INSERT INTO contests (slug, title, format, starts_at, ends_at, created_by)
                VALUES ('moc-ky-thi', 'Kỳ thi chưa mở', 'ICPC', now() + interval '1 day',
                        now() + interval '2 days', 2) RETURNING id
                """).query(Long.class).single();
        jdbc.sql("""
                INSERT INTO contest_problems (contest_id, problem_id, label)
                VALUES (:kyThi, :de, 'A')
                """).param("kyThi", kyThi).param("de", kin).update();
        long viec = jdbc.sql("""
                INSERT INTO jobs (type, status, params, created_by, finished_at, error_message)
                VALUES ('TESTDATA_IMPORT', 'FAILED', '{"problemId": 1}', 2, now(), :moc) RETURNING id
                """).param("moc", MOC_VIEC).query(Long.class).single();
        jdbc.sql("INSERT INTO audit_log (action, entity_type) VALUES (:moc, 'x')")
                .param("moc", MOC_NHAT_KY).update();
        jdbc.sql("""
                INSERT INTO login_attempts (handle_tried, client_ip, succeeded)
                VALUES ('dev', CAST(:ip AS inet), FALSE)
                """).param("ip", IP_NGUOI_KHAC).update();
        jdbc.sql("""
                INSERT INTO users (id, handle, email, display_name, role)
                OVERRIDING SYSTEM VALUE VALUES
                (901, 'nguoi-la', 'nguoi-la@rieng.test', 'Người lạ', 'USER'),
                (902, 'setter-la', 'setter-la@rieng.test', 'Người ra đề khác', 'SETTER')
                """).update();
        assertThat(login("dev", MAT_KHAU_DEV).getStatusCode().value()).isEqualTo(200);
        bien = Map.of("{id}", List.of("" + baiCuaDev), "{jobId}", List.of("" + viec),
                "{problemId}", List.of("1", "" + nhap, "" + kin),
                "{code}", List.of("A-PLUS-B", "MOC-NHAP", "MOC-KIN"),
                "{contestId}", List.of("" + kyThi), "{slug}", List.of("moc-ky-thi"));
    }

    private long themDe(String ma, String moc, String trangThai) {
        return jdbc.sql("""
                INSERT INTO problems (code, title, statement_md, statement_hash, time_limit_ms,
                                      memory_limit_kb, owner_id, status, published_at)
                VALUES (:ma, :moc, :moc, encode(sha256(CAST(:moc AS bytea)), 'hex'), 1000, 262144, 2, :trangThai,
                        CASE WHEN :trangThai = 'DRAFT' THEN NULL ELSE now() END) RETURNING id
                """).param("ma", ma).param("moc", moc).param("trangThai", trangThai)
                .query(Long.class).single();
    }

    @Test
    @DisplayName("★ BM-44 · quét MỌI endpoint GET bằng khách, USER khác, SETTER khác: không mã nguồn, log biên dịch, đề kín, đề nháp, việc nền, nhật ký, email, băm nào của người khác lọt ra")
    void nguoi_ngoai_khong_thay_gi() {
        List<String> cam = new ArrayList<>(
                List.of(MOC_NGUON, MOC_LOG, MOC_NHAP, MOC_KIN, MOC_GOI_TEST, MOC_VIEC, MOC_NHAT_KY, IP_NGUOI_KHAC));
        cam.addAll(jdbc.sql("""
                SELECT input_sha256 FROM testcases WHERE NOT is_sample
                UNION SELECT output_sha256 FROM testcases WHERE NOT is_sample
                UNION SELECT source_sha256 FROM submissions
                UNION SELECT manifest_sha256 FROM testdata_versions
                """).query(String.class).list());

        quet(null, "", cam);
        quet(bearer(901, "nguoi-la", Role.USER), "nguoi-la", cam);
        quet(bearer(902, "setter-la", Role.SETTER), "setter-la", cam);
    }

    @Test
    @DisplayName("★ BM-45 · quét MỌI endpoint GET bằng ADMIN: băm mật khẩu, băm phiên, bí mật hai lớp và email người khác vẫn không ra")
    void admin_cung_khong_thay_bi_mat() {
        quet(bearer(ADMIN_ID, "admin", Role.ADMIN), "admin", List.of());
    }

    @Test
    @DisplayName("BM-44 · mốc có thật: chủ bài đọc được log biên dịch, chủ đề đọc được đề nháp và gói test, ADMIN đọc được nhật ký — không thì hai ca trên xanh vô nghĩa")
    void moc_co_that() {
        assertThat(guiTho("GET", "/api/v1/submissions/" + baiCuaDev, null, "Authorization", bearerDev()).body())
                .contains(MOC_LOG);
        assertThat(guiTho("GET", "/api/v1/problems/" + bien.get("{problemId}").get(1) + "/edit", null,
                "Authorization", bearer(SETTER_ID, "setter", Role.SETTER)).body()).contains(MOC_NHAP);
        assertThat(guiTho("GET", "/api/v1/problems/1/testdata", null,
                "Authorization", bearer(SETTER_ID, "setter", Role.SETTER)).body()).isEqualTo(MOC_GOI_TEST);
        assertThat(guiTho("GET", "/api/v1/admin/audit-log", null,
                "Authorization", bearer(ADMIN_ID, "admin", Role.ADMIN)).body()).contains(MOC_NHAT_KY);
    }

    private List<String> biMatVoiMoiNguoi(String chinhMinh) {
        List<String> ra = new ArrayList<>(jdbc.sql("""
                SELECT password_hash FROM users WHERE password_hash IS NOT NULL
                UNION SELECT token_sha256 FROM refresh_tokens
                UNION SELECT secret_enc FROM user_two_factor
                UNION SELECT email FROM users WHERE handle <> :chinhMinh
                """).param("chinhMinh", chinhMinh).query(String.class).list());
        assertThat(ra).as("một băm mật khẩu, một băm phiên, một bí mật hai lớp, ít nhất bốn email")
                .hasSizeGreaterThanOrEqualTo(7);
        return ra;
    }

    private void quet(String token, String chinhMinh, List<String> camThem) {
        List<String> cam = biMatVoiMoiNguoi(chinhMinh);
        cam.addAll(camThem);
        var duongDaQuet = new TreeSet<String>();
        List<String> lo = new ArrayList<>();
        for (var cua : bangDuong.getHandlerMethods().keySet()) {
            if (!cua.getMethodsCondition().getMethods().contains(RequestMethod.GET)) {
                continue;
            }
            for (String mau : cua.getPatternValues()) {
                if (mau.endsWith("/standings/stream")) {
                    continue;
                }
                for (String duong : dienBien(mau)) {
                    duongDaQuet.add(duong);
                    var res = token == null ? guiTho("GET", duong, null)
                            : guiTho("GET", duong, null, "Authorization", token);
                    assertThat(res.statusCode()).as(duong).isLessThan(500).isNotEqualTo(429);
                    String toan = res.headers().map() + res.body();
                    cam.stream().filter(toan::contains).forEach(b -> lo.add(duong + " → " + b));
                }
            }
        }
        assertThat(duongDaQuet).as("không quét được endpoint nào thì ca này không đo gì").hasSizeGreaterThan(20);
        assertThat(lo).isEmpty();
    }

    private List<String> dienBien(String mau) {
        List<String> ra = List.of(mau);
        for (var e : bien.entrySet()) {
            ra = ra.stream().flatMap(d -> d.contains(e.getKey())
                    ? e.getValue().stream().map(v -> d.replace(e.getKey(), v)) : java.util.stream.Stream.of(d)).toList();
        }
        return ra.stream().map(d -> d.replaceAll("\\{[^}]+}", "1")).toList();
    }
}
