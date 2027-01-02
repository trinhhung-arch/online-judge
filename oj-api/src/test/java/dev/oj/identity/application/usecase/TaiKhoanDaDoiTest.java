package dev.oj.identity.application.usecase;

import dev.oj.identity.application.DatabaseTwoFactorGate;
import dev.oj.identity.application.TotpChecker;
import dev.oj.identity.domain.UserStatus;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.config.AppPropertiesGia;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Access token còn hạn, nhưng tài khoản trong kho đã đổi sau khi token được phát. */
class TaiKhoanDaDoiTest {

    private final IdentityFakes.UsersGia users = new IdentityFakes.UsersGia();
    private final IdentityFakes.HaiLopGia haiLop = new IdentityFakes.HaiLopGia();

    private DatabaseTwoFactorGate cong(boolean batBuocHaiLop) {
        AppProperties props = mock(AppProperties.class, RETURNS_DEEP_STUBS);
        when(props.auth().requireAdminTwoFactor()).thenReturn(batBuocHaiLop);
        return new DatabaseTwoFactorGate(users, new TotpChecker(haiLop, new IdentityFakes.MaHoaGia(),
                AppPropertiesGia.macDinh(), new IdentityFakes.NhatKyGia(), Clock.systemUTC()), props);
    }

    @ParameterizedTest(name = "{0}, {1}")
    @CsvSource({"SETTER, ACTIVE", "USER, ACTIVE", "ADMIN, DISABLED", "ADMIN, ANONYMIZED"})
    @DisplayName("★ BM-120 · token ghi ADMIN mà kho không còn ghi thế → phiên hết hạn, dù có bắt buộc hai lớp hay không")
    void khong_con_la_admin(Role vaiTro, UserStatus trangThai) {
        long id = users.them("cuu-admin", null, vaiTro, trangThai, null);

        for (boolean batBuoc : new boolean[]{true, false}) {
            assertThatThrownBy(() -> cong(batBuoc).duocDungQuyenAdmin(id))
                    .hasFieldOrPropertyWithValue("code", "auth.token_het_han");
        }
    }

    @Test
    @DisplayName("vẫn là ADMIN đang hoạt động → chỉ còn cổng hai lớp quyết")
    void van_la_admin() {
        long id = users.them("admin", "admin@oj.test", Role.ADMIN, UserStatus.ACTIVE, "x");

        assertThat(cong(false).duocDungQuyenAdmin(id)).isTrue();
        assertThat(cong(true).duocDungQuyenAdmin(id)).isFalse();

        haiLop.luuBanNhap(id, "bi-mat");
        haiLop.bat(id, 1L);
        assertThat(cong(true).duocDungQuyenAdmin(id)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("★ QT-14 · tài khoản đã khoá hoặc đã ẩn danh → không ghi tên mới vào được, phiên coi như hết hạn")
    void khong_ghi_lai_duoc_ten(UserStatus trangThai) {
        long id = users.them("nguoi-cu", null, Role.USER, trangThai, null);

        assertThatThrownBy(() -> new UpdateProfileUseCase(IdentityFakes.nguoiGoi(id, Role.USER), users)
                .thucHien("Tên thật", null))
                .hasFieldOrPropertyWithValue("code", "auth.token_het_han");
        assertThat(users.theoId.get(id).displayName()).isEqualTo("nguoi-cu");
    }
}
