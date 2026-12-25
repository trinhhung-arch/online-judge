package dev.oj.problems.application;

import dev.oj.problems.application.ZipTestdataDocHaiTest.Muc;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static dev.oj.problems.application.ZipTestdataDocHaiTest.goiVoiManifest;
import static dev.oj.problems.application.ZipTestdataDocHaiTest.kiem;
import static dev.oj.problems.application.ZipTestdataDocHaiTest.muc;
import static dev.oj.problems.application.ZipTestdataDocHaiTest.zip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ZipTestdataCongKhaiTest {

    private static byte[] voiSamples(String giaTri) {
        return goiVoiManifest(("samples: " + giaTri).getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] muoiTest(String mauTen, String samples) {
        Muc[] m = new Muc[21];
        m[0] = muc("problem.yaml", "samples: " + samples);
        for (int i = 1; i <= 10; i++) {
            m[i * 2 - 1] = muc("tests/" + mauTen.formatted(i) + ".in", "de " + i);
            m[i * 2] = muc("tests/" + mauTen.formatted(i) + ".out", "dap an " + i);
        }
        return zip(m);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-14 · 'samples' viết kiểu mà YAML đọc ra số KHÁC (tràn 32 bit, số lẻ, hệ 8, hệ 2, hệ 16, hệ 60) → từ chối, và câu lỗi chép đúng giá trị đã viết")
    @ValueSource(strings = {"4294967297", "1.9", "010", "0b11", "0x10", "1:30",
            "01", "+1", "1_0", "1.0", "1e0", "0", "-1", "1001", "99999999999999999999"})
    void samples_bi_doc_thanh_so_khac(String viet) {
        assertThatThrownBy(() -> kiem(voiSamples("[1, " + viet + "]")))
                .hasFieldOrPropertyWithValue("code", "problem.manifest_samples")
                .hasMessageContaining("không nhận giá trị '" + viet + "'");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-14 · giá trị độc hại → vẫn 400 có mã, câu lỗi ngắn và không mang ký tự điều khiển")
    @ValueSource(strings = {"[!!int \"010\"]", "[\"\\0\\n\\e\"]", "[\"\\u202E1\"]", "&a [[*a]]", "[{a: 1}]",
            "[aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa]"})
    void gia_tri_doc_hai(String giaTri) {
        assertThatThrownBy(() -> kiem(voiSamples(giaTri)))
                .hasFieldOrPropertyWithValue("code", "problem.manifest_samples")
                .satisfies(e -> assertThat(e.getMessage())
                        .hasSizeLessThan(220).doesNotContainPattern("\\p{C}"));
    }

    @ParameterizedTest(name = "[{index}] tests/{0}")
    @DisplayName("★ BM-19 · đặt tên 1…10 không đệm số 0, khai samples: [1, 2] → từ chối và nêu tên cả hai tệp, không công khai test ẩn số 10")
    @CsvSource({"%d, tests/10, tests/2", "test%d, tests/test10, tests/test2",
            "a-%d.b, tests/a-10.b, tests/a-2.b"})
    void ten_khong_dem_so_khong(String mauTen, String theoChuCai, String theoSo) {
        assertThatThrownBy(() -> kiem(muoiTest(mauTen, "[1, 2]")))
                .hasFieldOrPropertyWithValue("code", "problem.samples_mo_ho")
                .hasMessageContaining("Số 2 trong 'samples'")
                .hasMessageContaining("chữ cái là " + theoChuCai + ",")
                .hasMessageContaining("thứ tự số là " + theoSo + ".");
    }

    @ParameterizedTest(name = "[{index}] tests/{0} · samples: {1}")
    @DisplayName("★ BM-19 · hai cách đếm chỉ cùng một tệp → vẫn nhận, và công khai đúng tệp ấy")
    @CsvSource(delimiter = '|', value = {"%02d | [1, 2] | tests/01.in tests/02.in",
            "%d | [1] | tests/1.in", "%d | [] | ''", "test-%03d | [10] | tests/test-010.in"})
    void ten_ro_rang_van_nhan(String mauTen, String samples, String congKhai) {
        assertThat(kiem(muoiTest(mauTen, samples)).cacTest())
                .filteredOn(ZipTestdataValidator.CapTest::laSample)
                .extracting(ZipTestdataValidator.CapTest::tenInput)
                .containsExactly(congKhai.isEmpty() ? new String[0] : congKhai.split(" "));
    }

    @Test
    @DisplayName("BM-19 · tên là chữ, dài ngắn khác nhau → không có gì mơ hồ, vẫn đánh số theo chữ cái")
    void ten_chu_khong_bi_tu_choi_nham() {
        assertThat(kiem(zip(muc("problem.yaml", "samples: [2, 3]"),
                muc("tests/to.in", "1"), muc("tests/to.out", "1"),
                muc("tests/ngau-nhien.in", "2"), muc("tests/ngau-nhien.out", "2"),
                muc("tests/nho.in", "3"), muc("tests/nho.out", "3"))).cacTest())
                .extracting(ZipTestdataValidator.CapTest::tenInput)
                .containsExactly("tests/ngau-nhien.in", "tests/nho.in", "tests/to.in");
    }
}
