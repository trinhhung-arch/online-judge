package dev.oj.problems.application;

import dev.oj.problems.domain.ProblemsException;
import dev.oj.problems.domain.TestdataLimits;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static dev.oj.problems.application.ZipTestdataDocHaiTest.biTuChoi;
import static dev.oj.problems.application.ZipTestdataDocHaiTest.goiVoiManifest;
import static dev.oj.problems.application.ZipTestdataDocHaiTest.kiem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class ProblemYamlDocHaiTest {

    private final ZipTestdataValidator validator = new ZipTestdataValidator();

    @Test
    @DisplayName("★ BM-13 · mục lục đúng 64 KB → nhận; thêm 1 byte → từ chối trước khi đưa cho trình đọc YAML")
    void bien_kich_thuoc() {
        byte[] vua = "#".repeat(TestdataLimits.MAX_SAMPLE_BYTES).getBytes(StandardCharsets.UTF_8);
        byte[] du = "#".repeat(TestdataLimits.MAX_SAMPLE_BYTES + 1).getBytes(StandardCharsets.UTF_8);

        assertThat(validator.kiem(new ByteArrayInputStream(goiVoiManifest(vua)), 1_000_000).cacTest())
                .hasSize(1);
        assertThatThrownBy(() ->
                validator.kiem(new ByteArrayInputStream(goiVoiManifest(du)), 1_000_000))
                .hasFieldOrPropertyWithValue("code", "problem.manifest_qua_lon");
    }

    @Test
    @DisplayName("★ BM-13 · bom bí danh YAML (tỉ tiếng cười) → từ chối trong vài giây, không phình bộ nhớ")
    void bom_bi_danh() {
        var yaml = new StringBuilder("a0: &a0 [x,x,x,x,x,x,x,x,x]\n");
        for (int i = 1; i <= 12; i++) {
            yaml.append("a").append(i).append(": &a").append(i).append(" [")
                    .append(("*a" + (i - 1) + ",").repeat(9)).append("x]\n");
        }
        byte[] goi = goiVoiManifest(yaml.toString().getBytes(StandardCharsets.UTF_8));

        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> biTuChoi(goi, "problem.manifest_hong"));
    }

    @ParameterizedTest(name = "[{index}] lồng bằng {0}")
    @DisplayName("★ BM-13 · lồng 20 000 tầng → 400, không tràn ngăn xếp")
    @ValueSource(strings = {"[", "{a: ", "- "})
    void long_sau(String mo) {
        byte[] yaml = ("samples: " + ("- ".equals(mo) ? "\n" : "") + mo.repeat(20_000))
                .getBytes(StandardCharsets.UTF_8);

        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                assertThatThrownBy(() -> validator.kiem(
                        new ByteArrayInputStream(goiVoiManifest(yaml)), 1_000_000))
                        .isInstanceOf(ProblemsException.class));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-13 · thẻ YAML gọi lớp Java, nạp file, nạp URL → từ chối, không thực thi")
    @ValueSource(strings = {
            "samples: !!java.net.URL [\"http://127.0.0.1:9/x\"]",
            "samples: !!java.io.File [\"/etc/passwd\"]",
            "samples: !!java.lang.ProcessBuilder [[\"calc\"]]",
            "!!javax.script.ScriptEngineManager [!!java.net.URLClassLoader [[!!java.net.URL [\"http://127.0.0.1:9/\"]]]]",
            "samples: !<tag:yaml.org,2002:java.lang.Runtime> {}",
            "samples: !!com.sun.rowset.JdbcRowSetImpl {dataSourceName: 'ldap://127.0.0.1:9/x', autoCommit: true}",
            "%TAG ! tag:yaml.org,2002:\n---\nsamples: !java.lang.Thread []"})
    void the_goi_lop_java(String yaml) {
        biTuChoi(goiVoiManifest(yaml.getBytes(StandardCharsets.UTF_8)), "problem.manifest_hong");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-14 · 'samples' chứa giá trị ngoài 1..1000 hoặc không phải số → từ chối, không công khai nhầm test nào")
    @ValueSource(strings = {"[0]", "[-1]", "[1001]", "[2147483647]", "[-2147483648]", "['1']",
            "[true]", "[null]", "[[1]]", "[{a: 1}]", "[.inf]", "[-.inf]", "[.nan]", "'1'", "1", "{1: 2}"})
    void samples_sai(String giaTri) {
        biTuChoi(goiVoiManifest(("samples: " + giaTri).getBytes(StandardCharsets.UTF_8)),
                "problem.manifest_samples");
    }

    @Test
    @DisplayName("★ BM-18 · khoá lạ dài 60 000 ký tự trong problem.yaml → câu lỗi không chép lại cả khoá")
    void khoa_dai_khong_chep_vao_cau_loi() {
        assertThatThrownBy(() -> kiem(goiVoiManifest(
                ("? " + "k".repeat(60_000) + "\n: 1").getBytes(StandardCharsets.UTF_8))))
                .isInstanceOfSatisfying(ProblemsException.class, e ->
                        assertThat(e.publicMessage().length()).isLessThan(1_000));
    }
}
