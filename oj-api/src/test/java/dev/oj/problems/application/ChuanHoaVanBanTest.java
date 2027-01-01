package dev.oj.problems.application;

import dev.oj.problems.domain.ProblemsException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class ChuanHoaVanBanTest {

    private static final String BOM = "\uFEFF";

    static Stream<Arguments> tepWindows() {
        return Stream.of(
                arguments("1 2\r\n3\r\n", "1 2\n3\n"),
                arguments(BOM + "1 2\n", "1 2\n"),
                arguments(BOM + "xin chào\r\n", "xin chào\n"),
                arguments("a\r\r\nb\r", "a\nb"),
                arguments("giữa\rdòng\r\n", "giữa\rdòng\n"),
                arguments("\r\n\r\n", "\n\n"),
                arguments(BOM, ""));
    }

    @ParameterizedTest(name = "[{index}]")
    @MethodSource("tepWindows")
    @DisplayName("★ BT-05 · bỏ BOM ở đầu tệp và \\r ở cuối dòng, chữ còn lại giữ nguyên")
    void doi_sang_kieu_linux(String tho, String mongDoi) {
        assertThat(new String(ChuanHoaVanBan.kieuLinux("tests/01.in", utf8(tho)), StandardCharsets.UTF_8))
                .isEqualTo(mongDoi);
    }

    @ParameterizedTest(name = "[{index}]")
    @ValueSource(strings = {"", "1 2\n3\n", "không có dòng cuối", "giữa\rdòng\n", "giữa" + BOM + "tệp\n", "ï»"})
    @DisplayName("★ BT-05 · tệp vốn đã đúng → trả lại chính nó, không đổi một byte")
    void tep_linux_giu_nguyen(String noiDung) {
        byte[] tep = utf8(noiDung);

        assertThat(ChuanHoaVanBan.kieuLinux("tests/01.in", tep)).isSameAs(tep).isEqualTo(utf8(noiDung));
    }

    @Test
    @DisplayName("★ BT-05 · tệp UTF-16 → từ chối, nêu tên tệp và cách chữa, không nhắc gì tới nội dung")
    void utf16_bi_tu_choi() {
        assertThatThrownBy(() -> ChuanHoaVanBan.kieuLinux("tests/07.out",
                "4242\r\n".getBytes(StandardCharsets.UTF_16)))
                .isInstanceOf(ProblemsException.class)
                .hasFieldOrPropertyWithValue("code", "problem.test_khong_phai_utf8")
                .hasMessageContaining("tests/07.out")
                .hasMessageContaining("UTF-8")
                .hasMessageNotContaining("42");
    }

    @Test
    @DisplayName("BT-05 · 32MB toàn \\r → xong ngay, không quét đi quét lại")
    void dai_toan_cr_khong_cham_lai() {
        byte[] tep = new byte[32 * 1024 * 1024];
        Arrays.fill(tep, (byte) '\r');
        tep[tep.length - 1] = '\n';

        assertTimeoutPreemptively(Duration.ofSeconds(10), () ->
                assertThat(ChuanHoaVanBan.kieuLinux("tests/01.in", tep)).isEqualTo(utf8("\n")));
    }

    private static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }
}
