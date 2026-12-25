package dev.oj.identity.application.usecase;

import dev.oj.identity.application.PasswordChecker;
import dev.oj.identity.application.TotpChecker;
import dev.oj.identity.domain.IdentityException;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.config.AppPropertiesGia;
import dev.oj.platform.error.DomainException;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ThuMatKhauTrongPhienTest {

    private static final Clock DONG_HO =
            Clock.fixed(Instant.parse("2026-12-22T03:00:00Z"), ZoneOffset.UTC);
    private static final String MAT_KHAU = "matkhau-tot-123";
    private static final int TRAN = 10;

    private final IdentityFakes.UsersGia users = new IdentityFakes.UsersGia();
    private final IdentityFakes.BamGia hasher = new IdentityFakes.BamGia();
    private final IdentityFakes.HaiLopGia haiLop = new IdentityFakes.HaiLopGia();
    private final IdentityFakes.MaHoaGia maHoa = new IdentityFakes.MaHoaGia();
    private final IdentityFakes.NhatKyGia nhatKy = new IdentityFakes.NhatKyGia();
    private final IdentityFakes.DemGia dem = new IdentityFakes.DemGia(DONG_HO);
    private final AppProperties props = AppPropertiesGia.macDinh();
    private final PasswordChecker checker = new PasswordChecker(users, hasher, dem, props);
    private final long nan = users.taoMoi("nan-nhan", "nan@oj.test", "Nạn nhân", hasher.bam(MAT_KHAU));
    private final long khac = users.taoMoi("nguoi-khac", "khac@oj.test", "Khác", hasher.bam(MAT_KHAU));

    @Test
    @DisplayName("★ quá 10 lượt trong 15 phút → 429 kèm thời gian chờ, kể cả khi lượt đó gõ ĐÚNG")
    void qua_tran_thi_dung_cung_bi_tu_choi() {
        for (int i = 0; i < TRAN; i++) {
            assertThatThrownBy(() -> checker.kiem(nan, "doan-mo"))
                    .hasFieldOrPropertyWithValue("code", "identity.sai_mat_khau_cu");
        }

        assertThatThrownBy(() -> checker.kiem(nan, MAT_KHAU))
                .as("trả lời khác nhau ở lượt vượt trần là vẫn cho dò tiếp")
                .isInstanceOf(IdentityException.class)
                .hasFieldOrPropertyWithValue("kind", DomainException.Kind.RATE_LIMITED)
                .hasFieldOrPropertyWithValue("code", "identity.thu_mat_khau_qua_nhieu")
                .hasFieldOrPropertyWithValue("retryAfter", Duration.ofMinutes(15));
        assertThatCode(() -> checker.kiem(khac, MAT_KHAU))
                .as("trần tính theo tài khoản").doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ bật 2FA, tắt 2FA và đổi mật khẩu dùng CHUNG một bộ đếm — không nhân ba số lượt dò")
    void ba_thao_tac_chung_bo_dem() {
        haiLop.luuBanNhap(nan, maHoa.maHoa("JBSWY3DPEHPK3PXP"));
        haiLop.bat(nan, 1L);
        var nguoiGoi = IdentityFakes.nguoiGoi(nan, Role.USER);
        var haiLopUc = new TwoFactorUseCase(nguoiGoi, users, haiLop, maHoa, checker,
                new TotpChecker(haiLop, maHoa, props, nhatKy, DONG_HO),
                new IdentityFakes.TokensGia(), nhatKy, DONG_HO);
        var doiMatKhau = new ChangePasswordUseCase(nguoiGoi, users, hasher, checker,
                new IdentityFakes.TokensGia(), nhatKy, new IdentityFakes.TxGia());

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> haiLopUc.batDau("doan-mo"))
                    .hasFieldOrPropertyWithValue("code", "identity.sai_mat_khau_cu");
        }
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> haiLopUc.tat("doan-mo", "000000"))
                    .hasFieldOrPropertyWithValue("code", "identity.sai_mat_khau_cu");
            assertThatThrownBy(() -> doiMatKhau.thucHien("doan-mo", "mat-khau-moi-456"))
                    .hasFieldOrPropertyWithValue("code", "identity.sai_mat_khau_cu");
        }

        assertThatThrownBy(() -> doiMatKhau.thucHien(MAT_KHAU, "mat-khau-moi-456"))
                .hasFieldOrPropertyWithValue("code", "identity.thu_mat_khau_qua_nhieu");
        assertThat(users.bamMatKhau.get(nan)).isEqualTo(hasher.bam(MAT_KHAU));
        assertThat(haiLop.tim(nan)).get().extracting("enabled").isEqualTo(true);
    }

    @Test
    @DisplayName("★ Redis hỏng: mất phần đếm, KHÔNG mất phần kiểm mật khẩu")
    void redis_hong_van_kiem_mat_khau() {
        dem.hong = true;

        assertThatThrownBy(() -> checker.kiem(nan, "doan-mo"))
                .hasFieldOrPropertyWithValue("code", "identity.sai_mat_khau_cu");
        assertThatCode(() -> checker.kiem(nan, MAT_KHAU)).doesNotThrowAnyException();
    }
}
