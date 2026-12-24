package dev.oj.identity.domain;

import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IdentityDomainTest {

    @Nested
    @DisplayName("Handle")
    class Handle {

        @Test
        @DisplayName("★ regex ở Java trùng đúng CHECK trong V1")
        void trung_voi_rang_buoc_database() throws Exception {
            String v1 = Files.readString(Path.of(
                    "src/main/resources/db/migration/V1__nen_tang_users_languages_hosts.sql"),
                    StandardCharsets.UTF_8);

            assertThat(v1)
                    .describedAs("V1 phải chứa nguyên văn regex của User.HANDLE_REGEX")
                    .contains(User.HANDLE_REGEX);
        }

        @Test
        @DisplayName("★ regex ở Java trùng đúng pattern của ô tên đăng nhập trong login.html")
        void trung_voi_form_dang_ky() throws Exception {
            String html = Files.readString(
                    Path.of("src/main/resources/static/login.html"), StandardCharsets.UTF_8);

            assertThat(html)
                    .describedAs("login.html phải chứa pattern=\"%s\"", User.HANDLE_REGEX)
                    .contains("pattern=\"" + User.HANDLE_REGEX + "\"");
        }

        @Test
        @DisplayName("nhận chữ, số, chấm, gạch dưới, gạch ngang — dài 3 tới 32")
        void chap_nhan_dang_hop_le() {
            for (String tot : new String[]{"abc", "a_b.c-d", "Nguoi123", "a".repeat(32)}) {
                User.kiemTraHandle(tot);
            }
        }

        @Test
        @DisplayName("từ chối quá ngắn, quá dài, khoảng trắng, ký tự tiếng Việt, ký tự SQL")
        void tu_choi_dang_sai() {
            for (String xau : new String[]{null, "", "ab", "a".repeat(33), "co khoang trang",
                    "nguoi-việt", "a'--", "a@b", "<script>"}) {
                assertThatThrownBy(() -> User.kiemTraHandle(xau))
                        .describedAs("handle '%s'", xau)
                        .isInstanceOf(IdentityException.class);
            }
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @DisplayName("★ BM-30 · handle nhìn GIỐNG 'admin' (chữ Cyrillic, chữ toàn khổ, ký tự vô hình, đảo chiều) → từ chối, kể cả sau khi chuẩn hoá")
        @ValueSource(strings = {"\u0430dmin", "adm\u0456n", "\uFF41\uFF44\uFF4D\uFF49\uFF4E", "admin\u200B",
                "ad\u00ADmin", "\u202Enimda", "ad\u0000min", "ad\nmin", "ADM\u0130N", "adm\u0131n", "admin\u00A0",
                "admin/../x", "admin?x=1", "admin#", "admin%00", "admin;", "admin,dev"})
        void handle_nhin_giong(String giaMao) {
            assertThatThrownBy(() -> User.kiemTraHandle(User.chuanHoaHandle(giaMao)))
                    .hasFieldOrPropertyWithValue("code", "identity.handle_khong_hop_le");
        }

        @Test
        @DisplayName("chuẩn hoá hạ chữ thường và cắt khoảng trắng — khớp lower(handle) của index")
        void chuan_hoa() {
            assertThat(User.chuanHoaHandle("  NguoiDung  ")).isEqualTo("nguoidung");
            assertThat(User.chuanHoaHandle(null)).isNull();
        }
    }

    @Nested
    @DisplayName("★ Email và tên hiển thị — thứ người lạ viết, đi vào thư gửi cho người khác")
    class EmailVaTenHienThi {

        @ParameterizedTest(name = "[{index}] {0}")
        @DisplayName("★ BM-31 · email chèn thêm header thư, thêm người nhận, hoặc không có tên miền → từ chối")
        @ValueSource(strings = {"a@b.co\r\nBcc: c@d.co", "a@b.co\nSubject: x", "a@b.co,c@d.co", "a@b.co;c@d.co",
                "a@b.co c@d.co", "a@b", "@b.co", "a@", "a.b.co", "a@@b.co", "a@b@c.co", "a\t@b.co", " ", ""})
        void email_doc_hai(String email) {
            assertThatThrownBy(() -> User.kiemTraEmail(User.chuanHoaEmail(email)))
                    .hasFieldOrPropertyWithValue("code", "identity.email_khong_hop_le");
        }

        @Test
        @DisplayName("BM-31 · email đúng 254 ký tự → nhận; 255 ký tự → từ chối")
        void bien_do_dai_email() {
            User.kiemTraEmail("a".repeat(249) + "@b.co");

            assertThatThrownBy(() -> User.kiemTraEmail("a".repeat(250) + "@b.co"))
                    .hasFieldOrPropertyWithValue("code", "identity.email_khong_hop_le");
        }

        @Test
        @DisplayName("★ BM-32 · tên hiển thị là chuỗi định dạng (%s %n %1$s) → thư in nguyên văn, không thay, không ném lỗi")
        void ten_la_chuoi_dinh_dang() {
            assertThat(ThuXacMinhEmail.than("%s%n%1$s%x", "123456", 30))
                    .contains("%s%n%1$s%x").containsOnlyOnce("123456");
        }
    }

    @Nested
    @DisplayName("★ Mật khẩu — trần 72 byte là một lỗi bảo mật thật")
    class MatKhau {

        @Test
        @DisplayName("dưới 8 ký tự bị từ chối")
        void qua_ngan() {
            assertThatThrownBy(() -> PasswordPolicy.kiemTra("1234567"))
                    .hasFieldOrPropertyWithValue("code", "identity.mat_khau_qua_ngan");
        }

        @Test
        @DisplayName("★ quá 72 BYTE bị từ chối — BCrypt cắt cụt im lặng ở đó")
        void qua_72_byte() {
            String bay_muoi_hai = "a".repeat(72);
            PasswordPolicy.kiemTra(bay_muoi_hai);

            assertThatThrownBy(() -> PasswordPolicy.kiemTra(bay_muoi_hai + "phan-duoi-bi-cat"))
                    .hasFieldOrPropertyWithValue("code", "identity.mat_khau_qua_dai");
        }

        @Test
        @DisplayName("★ đếm theo BYTE chứ không theo ký tự — tiếng Việt tốn 2-3 byte mỗi chữ")
        void dem_theo_byte_khong_theo_ky_tu() {
            String tiengViet = "ậ".repeat(30);
            assertThat(tiengViet).hasSize(30);
            assertThat(tiengViet.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(72);

            assertThatThrownBy(() -> PasswordPolicy.kiemTra(tiengViet))
                    .hasFieldOrPropertyWithValue("code", "identity.mat_khau_qua_dai");
        }
    }

    @Nested
    @DisplayName("★ Bất biến #9 — không đối tượng nào tự in ra bí mật")
    class KhongRoRiQuaToString {

        @Test
        @DisplayName("Credentials.toString() không chứa băm mật khẩu")
        void credentials_khong_lo_bam() {
            var c = new Credentials(1L, "dev", Role.USER, UserStatus.ACTIVE,
                    "$2a$12$BAM-MAT-KHAU-THAT-KHONG-DUOC-VAO-LOG");

            assertThat(c.toString()).doesNotContain("$2a$12$", "BAM-MAT-KHAU-THAT");
        }

        @Test
        @DisplayName("RefreshTokenSecret.toString() không chứa giá trị thô")
        void token_khong_lo_gia_tri_tho() {
            var s = RefreshTokenSecret.sinh();

            assertThat(s.toString()).doesNotContain(s.giaTriTho());
        }

        @Test
        @DisplayName("★ BM-35 · refresh token thô mang 256 bit ngẫu nhiên, 10 000 cái không trùng, chỉ gồm ký tự an toàn cho URL")
        void token_du_ngau_nhien() {
            var daThay = new java.util.HashSet<String>();
            for (int i = 0; i < 10_000; i++) {
                String tho = RefreshTokenSecret.sinh().giaTriTho();
                assertThat(tho).matches("[A-Za-z0-9_-]{43}");
                daThay.add(tho);
            }
            assertThat(daThay).hasSize(10_000);
        }

        @Test
        @DisplayName("★ BM-35 · mã dự phòng 50 bit ngẫu nhiên, 10 000 mã không trùng; khớp phân biệt hoa thường và khoảng trắng")
        void ma_du_phong_du_ngau_nhien() {
            var daThay = new java.util.HashSet<String>();
            for (int i = 0; i < 10_000; i++) {
                String ma = MaDuPhong.sinh();
                assertThat(ma).matches("[A-Z2-7]{10}");
                daThay.add(ma);
            }
            assertThat(daThay).hasSize(10_000);

            String ma = MaDuPhong.sinh();
            assertThat(MaDuPhong.khop(ma, MaDuPhong.bam(ma))).isTrue();
            assertThat(MaDuPhong.khop(ma + " ", MaDuPhong.bam(ma))).isFalse();
            assertThat(MaDuPhong.khop(MaDuPhong.bam(ma), MaDuPhong.bam(ma)))
                    .as("ai đọc được bản băm trong DB cũng không dùng thẳng nó làm mã được").isFalse();
        }

        @Test
        @DisplayName("băm token ổn định và là 64 ký tự hex — khớp CHAR(64) của schema")
        void bam_on_dinh() {
            var s = RefreshTokenSecret.sinh();

            assertThat(s.sha256Hex()).hasSize(64).matches("[0-9a-f]{64}");
            assertThat(RefreshTokenSecret.bam(s.giaTriTho())).isEqualTo(s.sha256Hex());
            assertThat(RefreshTokenSecret.sinh().giaTriTho()).isNotEqualTo(s.giaTriTho());
        }
    }

    @Nested
    @DisplayName("Vòng đời tài khoản và phiên")
    class VongDoi {

        @Test
        @DisplayName("chỉ ACTIVE mới đăng nhập được")
        void chi_active_dang_nhap_duoc() {
            assertThat(UserStatus.ACTIVE.canLogIn()).isTrue();
            assertThat(UserStatus.DISABLED.canLogIn()).isFalse();
            assertThat(UserStatus.ANONYMIZED.canLogIn()).isFalse();
        }

        @Test
        @DisplayName("tài khoản đã ẩn danh hoá không có mật khẩu nào khớp được")
        void an_danh_thi_khong_dang_nhap_duoc() {
            var c = new Credentials(1L, "cu", Role.USER, UserStatus.ANONYMIZED, null);

            assertThat(c.coTheDangNhap()).isFalse();
        }

        @Test
        @DisplayName("refresh token: thu hồi và hết hạn là hai chuyện khác nhau")
        void hieu_luc_cua_token() {
            Instant t = Instant.parse("2026-08-29T10:00:00Z");
            var song = new RefreshToken(1, 1, t, t.plusSeconds(600), null, null);
            var thuHoi = new RefreshToken(2, 1, t, t.plusSeconds(600), t.plusSeconds(1), null);
            var hetHan = new RefreshToken(3, 1, t.minusSeconds(600), t.minusSeconds(1), null, null);

            assertThat(song.conHieuLuc(t.plusSeconds(1))).isTrue();
            assertThat(thuHoi.conHieuLuc(t.plusSeconds(2))).isFalse();
            assertThat(hetHan.conHieuLuc(t)).isFalse();
            assertThat(hetHan.daThuHoi()).isFalse();
        }

        @Test
        @DisplayName("tên hiển thị sau ẩn danh hoá theo đúng frplan.md")
        void ten_sau_an_danh() {
            assertThat(User.tenHienThiSauAnDanh(1234)).isEqualTo("[đã xoá #1234]");
        }
    }
}
