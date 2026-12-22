package dev.oj.identity.application.usecase;

import dev.oj.identity.application.EmailVerificationIssuer;
import dev.oj.identity.domain.MaXacMinhEmail;
import dev.oj.identity.domain.UserStatus;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.config.AppPropertiesGia;
import dev.oj.platform.config.EmailVerificationProperties;
import dev.oj.platform.error.DomainException;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KhoangChoGuiThuTest {

    private static final Clock DONG_HO =
            Clock.fixed(Instant.parse("2026-12-22T03:00:00Z"), ZoneOffset.UTC);
    private static final int TOI_DA = 5;

    private final IdentityFakes.UsersGia users = new IdentityFakes.UsersGia();
    private final IdentityFakes.XacMinhEmailGia maXacMinh = new IdentityFakes.XacMinhEmailGia();
    private final IdentityFakes.ThuGia hopThu = new IdentityFakes.ThuGia();
    private final IdentityFakes.DemGia dem = new IdentityFakes.DemGia(DONG_HO);
    private final AppProperties props = AppPropertiesGia.voiXacMinhEmail(new EmailVerificationProperties(
            true, "oj@vi-du.test", Duration.ofMinutes(30), TOI_DA, Duration.ofSeconds(60)));
    private final long userId = users.them("nguoi", "nan-nhan@oj.test", Role.USER, UserStatus.ACTIVE, "bam");

    KhoangChoGuiThuTest() {
        maXacMinh.bayGio = DONG_HO.instant();
    }

    private void gui() {
        var issuer = new EmailVerificationIssuer(maXacMinh, hopThu, props, DONG_HO, dem);
        new SendVerificationEmailUseCase(IdentityFakes.nguoiGoi(userId, Role.USER),
                users, maXacMinh, issuer, props, DONG_HO).thucHien();
    }

    private void goSaiToiKhiMaChet() {
        var xacNhan = new ConfirmEmailUseCase(IdentityFakes.nguoiGoi(userId, Role.USER),
                users, maXacMinh, new IdentityFakes.NhatKyGia(), props);
        String sai = "000000".equals(hopThu.maMoiNhat()) ? "111111" : "000000";
        for (int i = 0; i < TOI_DA; i++) {
            assertThatThrownBy(() -> xacNhan.thucHien(sai)).isInstanceOf(DomainException.class);
        }
        assertThat(maXacMinh.timMaDangSong(userId)).as("mã đã chết").isEmpty();
    }

    @Test
    @DisplayName("★ gõ sai cho mã chết rồi xin mã mới ngay → 429: hộp thư nhận thư có thể là của người khác")
    void ma_chet_khong_xoa_khoang_cho() {
        gui();
        goSaiToiKhiMaChet();

        assertThatThrownBy(this::gui)
                .hasFieldOrPropertyWithValue("kind", DomainException.Kind.RATE_LIMITED)
                .hasFieldOrPropertyWithValue("code", "identity.gui_lai_qua_nhanh");
        assertThat(hopThu.daGui).hasSize(1);
    }

    @Test
    @DisplayName("★ lượt bị chặn không huỷ mã đang sống — nếu không thì bấm hai lần là hỏng mã trong thư vừa nhận")
    void luot_bi_chan_khong_huy_ma_dang_song() {
        dem.tang("thu:" + userId, Duration.ofSeconds(60));
        maXacMinh.luu(userId, MaXacMinhEmail.bam("246810"),
                DONG_HO.instant().plus(Duration.ofMinutes(30)));
        var issuer = new EmailVerificationIssuer(maXacMinh, hopThu, props, DONG_HO, dem);

        assertThatThrownBy(() -> issuer.phatVaGui(userId, "nan-nhan@oj.test", "Người"))
                .hasFieldOrPropertyWithValue("code", "identity.gui_lai_qua_nhanh");
        assertThat(maXacMinh.timMaDangSong(userId)).isPresent();
    }

    @Test
    @DisplayName("Redis hỏng thì vẫn gửi được thư đầu tiên, và khoảng chờ theo mã đang sống vẫn còn")
    void redis_hong_van_gui_duoc() {
        dem.hong = true;

        gui();

        assertThat(hopThu.daGui).hasSize(1);
        assertThatThrownBy(this::gui)
                .hasFieldOrPropertyWithValue("code", "identity.gui_lai_qua_nhanh");
    }
}
