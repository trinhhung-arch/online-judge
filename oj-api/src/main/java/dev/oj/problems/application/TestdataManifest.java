package dev.oj.problems.application;

import dev.oj.problems.domain.ProblemsException;
import dev.oj.problems.domain.TestdataLimits;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.Tag;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

final class TestdataManifest {

    private static final String KHOA_SAMPLES = "samples";

    private static final Set<String> KHOA_CUA_TRANG_SOAN_DE = Set.of(
            "code", "title", "statement", "statement_md",
            "time_limit_ms", "memory_limit_kb", "output_limit_kb",
            "checker", "checker_type", "checker_epsilon",
            "scoring", "scoring_mode", "feedback_level",
            "allow_public_solutions", "allow_view_solution_after_solved");

    private static final Set<String> KHOA_VE_DANH_SACH_TEST =
            Set.of("tests", "test", "testcases", "cases", "testdata");

    private static final class GiuCachVietSo extends SafeConstructor {

        GiuCachVietSo(LoaderOptions options) {
            super(options);
            yamlConstructors.put(Tag.FLOAT, new ConstructYamlStr());
            yamlConstructors.put(Tag.INT, new ConstructYamlStr() {
                @Override
                public Object construct(Node node) {
                    String viet = (String) super.construct(node);
                    return viet.matches("[1-9][0-9]{0,8}") ? Integer.valueOf(viet) : viet;
                }
            });
        }
    }

    private static void kiemKhoaLa(Map<?, ?> map) {
        for (Object khoa : map.keySet()) {
            if (KHOA_SAMPLES.equals(khoa)) {
                continue;
            }
            throw loi("problem.manifest_khoa_la",
                    "Khoá " + trich(khoa) + " trong " + TestdataLimits.MANIFEST + " không được đọc. "
                            + giaiThich(khoa instanceof String s ? s : ""));
        }
    }

    private static String giaiThich(String khoa) {
        if (KHOA_CUA_TRANG_SOAN_DE.contains(khoa)) {
            return "Thiết lập này đặt ở trang soạn đề, không ở gói testdata.";
        }
        if (KHOA_VE_DANH_SACH_TEST.contains(khoa)) {
            return "Thứ tự test lấy từ tên file trong tests/, không từ mục lục. "
                    + "Dùng 'samples: [1, 2]' để đánh dấu test nào là ví dụ.";
        }
        return TestdataLimits.MANIFEST + " chỉ nhận đúng một khoá: "
                + "'samples: [1, 2]' — danh sách số thứ tự của các test ví dụ.";
    }

    static Set<Integer> docSample(byte[] manifestTho) {
        LoaderOptions options = new LoaderOptions();
        options.setMaxAliasesForCollections(50);
        options.setCodePointLimit(TestdataLimits.MAX_SAMPLE_BYTES);

        Object doc;
        try {
            doc = new Yaml(new GiuCachVietSo(options))
                    .load(new String(manifestTho, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw loi("problem.manifest_hong",
                    TestdataLimits.MANIFEST + " không phải YAML hợp lệ.");
        }
        Set<Integer> sample = new TreeSet<>();
        if (doc == null) {
            return sample;
        }
        if (!(doc instanceof Map<?, ?> map)) {
            throw loi("problem.manifest_hong",
                    TestdataLimits.MANIFEST + " phải là một ánh xạ khoá–giá trị.");
        }

        kiemKhoaLa(map);

        Object ds = map.get("samples");
        if (ds == null) {
            return sample;
        }
        if (!(ds instanceof List<?> list)) {
            throw loi("problem.manifest_samples",
                    "Trường 'samples' phải là một danh sách số thứ tự test, ví dụ [1, 2].");
        }
        for (Object o : list) {
            if (!(o instanceof Integer n) || n > TestdataLimits.MAX_TEST) {
                throw loi("problem.manifest_samples",
                        "Trường 'samples' không nhận giá trị " + trich(o)
                                + ". Chỉ ghi số thứ tự test từ 1 tới " + TestdataLimits.MAX_TEST
                                + " bằng chữ số thường, không dấu nháy, không có số 0 ở đầu, "
                                + "ví dụ [1, 2].");
            }
            sample.add(n);
        }
        return sample;
    }

    static String trich(Object giaTri) {
        if (giaTri instanceof Collection<?> || giaTri instanceof Map<?, ?>) {
            return "lồng nhau";
        }
        String viet = String.valueOf(giaTri);
        int toiDa = TestdataLimits.MAX_DAI_TEN_TEST;
        return "'" + (viet.length() > toiDa ? viet.substring(0, toiDa) + "…" : viet)
                .replaceAll("\\p{C}", "?") + "'";
    }

    private static ProblemsException loi(String code, String thongDiep) {
        return ProblemsException.khongHopLe(code, thongDiep);
    }

    private TestdataManifest() {
    }
}
