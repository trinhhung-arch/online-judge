package dev.oj.it;

import dev.oj.platform.audit.AuditLog;
import dev.oj.platform.contest.ContestWindowQuery;
import dev.oj.platform.jobs.JobRepository;
import dev.oj.problems.application.NghiaVuChamLai;
import dev.oj.problems.application.TestdataImportJob;
import dev.oj.problems.application.ZipTestdataValidator;
import dev.oj.problems.application.port.TestdataRepository;
import dev.oj.problems.domain.ProblemsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TestdataTuWindowsIT extends PostgresIT {

    private static final String KHOA_GOI = "a".repeat(64);

    @Autowired ZipTestdataValidator validator;
    @Autowired TestdataRepository testdata;
    @Autowired AuditLog auditLog;
    @Autowired ContestWindowQuery lichThi;
    @Autowired JobRepository jobs;

    private KhoTestdataTrongBoNho kho;
    private TestdataImportJob job;

    @BeforeEach
    void dungJob() {
        kho = new KhoTestdataTrongBoNho();
        job = new TestdataImportJob(validator, kho, testdata, auditLog, new NghiaVuChamLai(jobs), lichThi);
    }

    @Test
    @DisplayName("★ BT-05 · gói soạn trên Windows cho ra đúng bộ test của gói soạn trên Linux, và người ra đề được báo")
    void goi_windows_ra_dung_bo_test_cua_goi_linux() throws IOException {
        var linux = nap(goi("", "\n"));
        var windows = nap(goi("\uFEFF", "\r\n"));

        assertThat(boTest(3)).hasSize(2).isEqualTo(boTest(2));
        assertThat(linux.suKien).noneMatch(s -> s.contains("Windows"));
        assertThat(windows.suKien).anyMatch(s -> s.contains("4 tệp test"));
    }

    @Test
    @DisplayName("★ BT-05 · có tệp UTF-16 → việc nạp hỏng, nêu tên tệp, đề giữ bộ test cũ")
    void tep_utf16_khong_thanh_bo_test() {
        var goi = goi("", "\n");
        goi.put("tests/02.out", "7\n".getBytes(StandardCharsets.UTF_16));

        assertThatThrownBy(() -> nap(goi))
                .isInstanceOf(ProblemsException.class)
                .hasFieldOrPropertyWithValue("code", "problem.test_khong_phai_utf8")
                .hasMessageContaining("tests/02.out");

        assertThat(jdbc.sql("SELECT current_testdata_version FROM problems WHERE id = :id")
                .param("id", PROBLEM_ID).query(Integer.class).single()).isEqualTo(1);
    }

    private List<Map<String, Object>> boTest(int phienBan) {
        return jdbc.sql("""
                        SELECT t.ordinal, t.is_sample, t.input_sha256, t.output_sha256, t.input_bytes,
                               t.output_bytes, s.input_text, s.output_text
                          FROM testcases t
                          LEFT JOIN sample_testcase_contents s ON s.testcase_id = t.id
                         WHERE t.problem_id = :id AND t.testdata_version = :v
                         ORDER BY t.ordinal
                        """)
                .param("id", PROBLEM_ID).param("v", phienBan).query().listOfRows();
    }

    private static Map<String, byte[]> goi(String dauTep, String xuongDong) {
        var m = new LinkedHashMap<String, byte[]>();
        Map.of("problem.yaml", "samples: [1]\n",
                        "tests/01.in", "2\n1 2\n", "tests/01.out", "xin chào\n",
                        "tests/02.in", "3\n4 5 6\n", "tests/02.out", "15\n")
                .forEach((ten, chu) -> m.put(ten,
                        (dauTep + chu.replace("\n", xuongDong)).getBytes(StandardCharsets.UTF_8)));
        return m;
    }

    private JobContextGia nap(Map<String, byte[]> goi) throws IOException {
        var zip = new ByteArrayOutputStream();
        try (var out = new ZipOutputStream(zip)) {
            for (var e : goi.entrySet()) {
                out.putNextEntry(new ZipEntry(e.getKey()));
                out.write(e.getValue());
            }
        }
        kho.dat(KHOA_GOI, zip.toByteArray());
        var ctx = new JobContextGia(Map.of("problemId", PROBLEM_ID, "zipSha256", KHOA_GOI,
                "zipBytes", (long) zip.size()), SETTER_ID);
        job.chay(ctx);
        return ctx;
    }
}
