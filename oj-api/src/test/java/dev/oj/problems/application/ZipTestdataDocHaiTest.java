package dev.oj.problems.application;

import dev.oj.problems.domain.ProblemsException;
import dev.oj.problems.domain.TestdataLimits;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ZipTestdataDocHaiTest {

    record Muc(String ten, byte[] noiDung) {
    }

    private static final ZipTestdataValidator VALIDATOR = new ZipTestdataValidator();

    static Muc muc(String ten, String noiDung) {
        return new Muc(ten, noiDung.getBytes(StandardCharsets.UTF_8));
    }

    static byte[] zip(Muc... cacMuc) {
        var ra = new ByteArrayOutputStream();
        try (var out = new ZipOutputStream(ra)) {
            for (Muc m : cacMuc) {
                out.putNextEntry(new ZipEntry(m.ten()));
                out.write(m.noiDung());
                out.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return ra.toByteArray();
    }

    static byte[] goiTot() {
        return zip(muc("problem.yaml", "samples: [1]\n"),
                muc("tests/01.in", "1 2\n"), muc("tests/01.out", "3\n"));
    }

    static byte[] goiVoiManifest(byte[] manifest) {
        return zip(new Muc("problem.yaml", manifest),
                muc("tests/01.in", "1 2\n"), muc("tests/01.out", "3\n"));
    }

    static ZipTestdataValidator.KetQua kiem(byte[] goi) {
        return VALIDATOR.kiem(new ByteArrayInputStream(goi), goi.length);
    }

    static void biTuChoi(byte[] goi, String ma) {
        assertThatThrownBy(() -> kiem(goi))
                .isInstanceOf(ProblemsException.class)
                .hasFieldOrPropertyWithValue("code", ma);
    }

    @Nested
    @DisplayName("★ Tên mục trong gói")
    class TenMuc {

        @ParameterizedTest(name = "[{index}] {0}")
        @DisplayName("★ BM-10 · tên lách danh sách cho phép (viết hoa, gạch ngược, dấu cách, chữ số toàn khổ, khoảng trắng cuối…) → từ chối")
        @ValueSource(strings = {
                "Tests/01.in", "TESTS/01.in", "tests/01.IN", "tests/01.in ", " tests/01.in",
                "tests\\01.in", "tests//01.in", "tests/a/01.in", "./tests/01.in", "/tests/01.in",
                "tests/..\\..\\x.in", "tests/%2e%2e/x.in", "tests/a b.in", "tests/01.in.exe",
                "tests/０１.in", "tests/é.in", "tests/a\u202Eni.in", "tests/a:b.in", "tests/a*.in",
                "tests/.in.", "tests/01", "tests/01.ans", "problem.yml", "PROBLEM.YAML",
                "__MACOSX/tests/._01.in", ".DS_Store", "META-INF/MANIFEST.MF"})
        void ten_lach_bi_tu_choi(String ten) {
            biTuChoi(zip(muc(ten, "x"), muc("problem.yaml", "")), "problem.zip_ten_file_la");
        }

        @ParameterizedTest(name = "[{index}] ký tự điều khiển {0}")
        @DisplayName("★ BM-10 · xuống dòng hoặc NUL ở cuối tên không lọt qua neo $ của biểu thức chính quy")
        @ValueSource(ints = {0, '\n', '\r', '\t', 0x85, 0x2028})
        void ky_tu_dieu_khien_cuoi_ten(int kyTu) {
            biTuChoi(zip(muc("tests/01.in" + (char) kyTu, "x"), muc("problem.yaml", "")),
                    "problem.zip_ten_file_la");
        }

        @Test
        @DisplayName("BM-10 · phần tên đúng 64 ký tự → nhận; 65 ký tự → từ chối")
        void bien_do_dai_ten() {
            String dai64 = "a".repeat(64);
            assertThat(kiem(zip(muc("problem.yaml", ""),
                    muc("tests/" + dai64 + ".in", "1"), muc("tests/" + dai64 + ".out", "1")))
                    .cacTest()).hasSize(1);

            biTuChoi(zip(muc("problem.yaml", ""), muc("tests/a" + dai64 + ".in", "1")),
                    "problem.zip_ten_file_la");
        }

        @Test
        @DisplayName("★ BM-18 · tên mục lạ → câu lỗi trích tối đa 64 ký tự, không mang ký tự điều khiển")
        void cau_loi_trich_ten_muc() {
            String dai64 = "x".repeat(64);

            cauLoiTrich(dai64, dai64);
            cauLoiTrich(dai64 + "y", dai64 + "…");
            cauLoiTrich("x".repeat(60_000), dai64 + "…");
            cauLoiTrich("tests/a\0b\n\u202Ec.in", "tests/a?b??c.in");
        }

        private void cauLoiTrich(String ten, String trich) {
            assertThatThrownBy(() -> kiem(zip(muc(ten, "1"))))
                    .hasFieldOrPropertyWithValue("code", "problem.zip_ten_file_la")
                    .hasMessageStartingWith("Gói chứa một mục không hợp lệ: '" + trich + "'. ");
        }

        @Test
        @DisplayName("BM-10 · hai tên chỉ khác hoa thường là hai test khác nhau — không ghi đè nhau")
        void khac_hoa_thuong_la_khac_test() {
            assertThat(kiem(zip(muc("problem.yaml", ""),
                    muc("tests/a.in", "1"), muc("tests/a.out", "1"),
                    muc("tests/A.in", "2"), muc("tests/A.out", "2"))).cacTest())
                    .extracting(ZipTestdataValidator.CapTest::tenInput)
                    .containsExactly("tests/A.in", "tests/a.in");
        }
    }

    @Nested
    @DisplayName("★ Số lượng và độ phình")
    class SoLuong {

        private byte[] goiCo(int soTest) {
            Muc[] m = new Muc[soTest * 2 + 1];
            m[0] = muc("problem.yaml", "");
            for (int i = 0; i < soTest; i++) {
                m[i * 2 + 1] = muc("tests/%04d.in".formatted(i), "1");
                m[i * 2 + 2] = muc("tests/%04d.out".formatted(i), "1");
            }
            return zip(m);
        }

        @Test
        @DisplayName("★ BM-11 · đúng 1000 test → nhận; 1001 test → từ chối")
        void bien_so_test() {
            assertThat(kiem(goiCo(TestdataLimits.MAX_TEST)).cacTest()).hasSize(1000);

            biTuChoi(goiCo(TestdataLimits.MAX_TEST + 1), "problem.zip_qua_nhieu_test");
        }

        @Test
        @DisplayName("★ BM-11 · 3000 file lẻ cặp (chỉ có .in) → dừng ở trần số mục, không đọc hết gói")
        void nhieu_file_le_cap() {
            Muc[] m = new Muc[3000];
            for (int i = 0; i < m.length; i++) {
                m[i] = muc("tests/%04d.in".formatted(i), "1");
            }
            biTuChoi(zip(m), "problem.zip_qua_nhieu_test");
        }

        @ParameterizedTest(name = "[{index}] {0} byte giải nén / gói {1} byte")
        @DisplayName("★ BM-11 · tỉ lệ nén đúng 100:1 → nhận; 101:1 → từ chối")
        @CsvSource({"10000, 100, true", "10100, 100, false"})
        void bien_ti_le_nen(int giaiNen, long zipByte, boolean nhan) {
            byte[] goi = zip(muc("problem.yaml", ""),
                    new Muc("tests/1.in", new byte[giaiNen - 1]), muc("tests/1.out", "1"));
            if (nhan) {
                assertThat(VALIDATOR.kiem(new ByteArrayInputStream(goi), zipByte).tongByte())
                        .isEqualTo(giaiNen);
            } else {
                assertThatThrownBy(() -> VALIDATOR.kiem(new ByteArrayInputStream(goi), zipByte))
                        .hasFieldOrPropertyWithValue("code", "problem.zip_bomb");
            }
        }

        @Test
        @DisplayName("★ BM-11 · bom chia nhỏ: 200 file, mỗi file một mình dưới ngưỡng, cộng lại vượt → vẫn chặn")
        void bom_chia_nho() {
            Muc[] m = new Muc[201];
            m[0] = muc("problem.yaml", "");
            for (int i = 0; i < 200; i++) {
                m[i + 1] = new Muc("tests/%03d.%s".formatted(i / 2, i % 2 == 0 ? "in" : "out"),
                        new byte[200_000]);
            }
            biTuChoi(zip(m), "problem.zip_bomb");
        }
    }

    @Nested
    @DisplayName("★ Gói hỏng có chủ ý")
    class GoiHong {

        @Test
        @DisplayName("★ BM-12 · cắt cụt ở MỌI vị trí → lỗi 400 có mã, không bao giờ là lỗi lạ")
        void cat_cut_moi_vi_tri() {
            byte[] goi = goiTot();
            for (int i = 0; i < goi.length; i++) {
                byte[] cut = Arrays.copyOf(goi, i);
                try {
                    kiem(cut);
                } catch (ProblemsException dung) {
                    assertThat(dung.code()).startsWith("problem.");
                } catch (RuntimeException e) {
                    throw new AssertionError("cắt ở byte " + i + " ném " + e, e);
                }
            }
        }

        @Test
        @DisplayName("BM-12 · gói đặt mật khẩu (cờ mã hoá bật) → 400, không đọc bừa")
        void goi_ma_hoa() {
            byte[] goi = goiTot();
            goi[6] |= 0x01;

            biTuChoi(goi, "problem.zip_hong");
        }

        @Test
        @DisplayName("BM-12 · nội dung bị sửa sau khi nén (CRC sai) → 400, không nạp một bộ test đã hỏng")
        void crc_sai() {
            byte[] goi = zip(muc("problem.yaml", ""), muc("tests/1.in", "1 2 3 4 5 6 7 8 9\n"),
                    muc("tests/1.out", "45\n"));
            int moTa = tim(goi, new byte[]{'P', 'K', 7, 8}, 1);
            goi[moTa + 4] ^= 0x7F;

            biTuChoi(goi, "problem.zip_hong");
        }

        @Test
        @DisplayName("★ BM-12 · file lai (ảnh GIF ở đầu, ZIP ở đuôi) → từ chối")
        void file_lai() {
            byte[] zip = goiTot();
            byte[] lai = new byte[zip.length + 32];
            System.arraycopy("GIF89a".getBytes(StandardCharsets.US_ASCII), 0, lai, 0, 6);
            System.arraycopy(zip, 0, lai, 32, zip.length);

            assertThatThrownBy(() -> kiem(lai)).isInstanceOf(ProblemsException.class);
        }

        private static int tim(byte[] trong, byte[] mau, int lanThu) {
            for (int i = 0, thay = 0; i <= trong.length - mau.length; i++) {
                if (Arrays.equals(trong, i, i + mau.length, mau, 0, mau.length)
                        && ++thay > lanThu) {
                    return i;
                }
            }
            throw new AssertionError("không thấy mẫu trong gói");
        }
    }
}
