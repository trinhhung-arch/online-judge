package dev.oj.identity.application.usecase;

import dev.oj.identity.application.SessionIssuer;
import dev.oj.identity.application.TotpChecker;
import dev.oj.identity.domain.UserStatus;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.security.JwtService;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DangNhapLucTaiKhoanDoiTest {

    private static final Clock DONG_HO =
            Clock.fixed(Instant.parse("2026-12-24T08:00:00Z"), ZoneOffset.UTC);
    private static final String DUNG = "matkhau-tot-123";

    private final AppProperties props = IdentityFakes.properties();
    private final IdentityFakes.BamGia hasher = new IdentityFakes.BamGia();
    private final IdentityFakes.UsersGia users = new IdentityFakes.UsersGia();
    private final IdentityFakes.TokensGia tokens = new IdentityFakes.TokensGia();
    private final IdentityFakes.LanThuGia lanThu = new IdentityFakes.LanThuGia();
    private final IdentityFakes.HaiLopGia haiLop = new IdentityFakes.HaiLopGia();
    private final long id = users.them("an", "an@oj.test", Role.USER, UserStatus.ACTIVE, hasher.bam(DUNG));

    @Test
    @DisplayName("★ FR-AUTH-04 · mật khẩu đổi xong trước lúc phát phiên → 401, tính là một lượt sai")
    void mat_khau_vua_doi() {
        users.truocKhiKhoa = () -> users.doiMatKhau(id, hasher.bam("mat-khau-moi-456"));

        biTuChoi("identity.sai_thong_tin");
        assertThat(lanThu.ghiNhan).containsExactly("an:false");
    }

    @Test
    @DisplayName("★ FR-ADM-03 · tài khoản bị vô hiệu hoá trước lúc phát phiên → 401")
    void vua_bi_vo_hieu_hoa() {
        users.truocKhiKhoa = () -> users.doiTrangThai(id, UserStatus.DISABLED.name());

        biTuChoi("identity.sai_thong_tin");
    }

    @Test
    @DisplayName("★ FR-AUTH-10 · hai lớp bật xong trước lúc phát phiên → đòi mã hai lớp")
    void vua_bat_hai_lop() {
        users.truocKhiKhoa = () -> {
            haiLop.luuBanNhap(id, new IdentityFakes.MaHoaGia().maHoa("JBSWY3DPEHPK3PXP"));
            haiLop.bat(id, 1L);
        };

        biTuChoi("identity.can_totp");
    }

    @Test
    @DisplayName("FR-ADM-03 · vai trò đổi xong trước lúc phát phiên → phiên mang vai trò mới")
    void vua_doi_vai_tro() {
        users.truocKhiKhoa = () -> users.doiVaiTro(id, Role.SETTER.name());

        assertThat(dangNhap().role()).isEqualTo(Role.SETTER);
    }

    private void biTuChoi(String ma) {
        assertThatThrownBy(this::dangNhap).hasFieldOrPropertyWithValue("code", ma);
        assertThat(tokens.theoBam).as("phiên đã phát").isEmpty();
    }

    private SessionIssuer.Session dangNhap() {
        var phatPhien = new SessionIssuer(new JwtService(props, DONG_HO), tokens, props, DONG_HO);
        var totp = new TotpChecker(haiLop, new IdentityFakes.MaHoaGia(), props,
                new IdentityFakes.NhatKyGia(), DONG_HO);
        return new LoginUseCase(users, hasher, lanThu, phatPhien, props, DONG_HO, totp, userId -> { },
                new IdentityFakes.TxGia()).thucHien("an", DUNG, "curl", "203.0.113.7", null);
    }
}
