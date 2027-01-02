package dev.oj.identity.application.usecase;

import dev.oj.identity.application.SessionIssuer;
import dev.oj.identity.domain.RefreshTokenSecret;
import dev.oj.identity.domain.UserStatus;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.security.JwtService;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** ADR 034: câu trả lời của lượt làm mới có thể không tới nơi, nên token vừa đổi còn gửi lại được trong 30 giây. */
class GuiLaiTokenVuaDoiTest {

    private static final Clock DONG_HO = Clock.fixed(Instant.parse("2026-12-26T08:00:00Z"), ZoneOffset.UTC);
    private static final String IP = "203.0.113.7";

    private final AppProperties props = IdentityFakes.properties();
    private final IdentityFakes.UsersGia users = new IdentityFakes.UsersGia();
    private final IdentityFakes.TokensGia tokens = new IdentityFakes.TokensGia();
    private final IdentityFakes.NhatKyGia nhatKy = new IdentityFakes.NhatKyGia();
    private final SessionIssuer phatPhien =
            new SessionIssuer(new JwtService(props, DONG_HO), tokens, props, DONG_HO);
    private final RefreshSessionUseCase lamMoi =
            new RefreshSessionUseCase(tokens, users, phatPhien, nhatKy, props, DONG_HO);

    private final long id = users.them("an", "an@oj.test", Role.USER, UserStatus.ACTIVE, "bam");
    private final String cu = phatPhien.phat(id, "an", Role.USER, "curl", IP).refreshToken();

    @Test
    @DisplayName("★ token mới không tới nơi, token cũ được gửi lại trong 30 giây → được cặp khác, mấy lần cũng vậy, và không ai bị coi là lộ")
    void gui_lai_trong_an_han() {
        String lan1 = doi(cu);
        troi(15);
        String lan2 = doi(cu);
        troi(14);
        String lan3 = doi(cu);

        assertThat(tokens.conSong()).as("chỉ cặp phát sau cùng").containsExactly(RefreshTokenSecret.bam(lan3));
        assertThat(lan3).isNotIn(cu, lan1, lan2);
        troi(900);
        assertThat(doi(lan3)).as("phiên dùng tiếp bình thường").isNotBlank();
        assertThat(nhatKy.hanhDong).isEmpty();
    }

    @Test
    @DisplayName("★ 30 giây tính từ lượt đổi đầu tiên: gửi lại giữa chừng không kéo dài thêm")
    void gui_lai_khong_keo_dai_an_han() {
        doi(cu);
        troi(20);
        doi(cu);
        troi(10);

        biCoiLaLo(cu);
    }

    @Test
    @DisplayName("★ token thay thế đã có người dùng → có hai bản sao, coi là lộ dù chưa quá 30 giây")
    void token_thay_the_da_dung() {
        doi(doi(cu));

        biCoiLaLo(cu);
    }

    @Test
    @DisplayName("★ token bị bỏ lại trong ân hạn mà về sau có người dùng → có hai bản sao, coi là lộ")
    void token_bi_bo_lai_duoc_dung_ve_sau() {
        String biBoLai = doi(cu);
        doi(cu);
        troi(30);

        biCoiLaLo(biBoLai);
    }

    @ParameterizedTest(name = "lệnh đăng xuất mang token cũ: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("★ FR-AUTH-03 · ân hạn không làm sống lại phiên đã đăng xuất, kể cả khi trang chưa nhận được token mới")
    void khong_song_lai_sau_dang_xuat(boolean bangTokenCu) {
        String moi = doi(cu);

        new LogoutUseCase(tokens).thucHien(bangTokenCu ? cu : moi);

        assertThat(tokens.conSong()).isEmpty();
        biCoiLaLo(cu);
    }

    @Test
    @DisplayName("★ ân hạn không làm sống lại phiên đã bị thu hồi, và không mở cửa cho tài khoản đã khoá")
    void khong_song_lai_sau_thu_hoi_hay_khoa() {
        doi(cu);
        users.doiTrangThai(id, UserStatus.DISABLED.name());
        biCoiLaLo(cu);

        users.doiTrangThai(id, UserStatus.ACTIVE.name());
        biCoiLaLo(cu);
    }

    private String doi(String token) {
        return lamMoi.thucHien(token, "curl", IP).refreshToken();
    }

    private void troi(long giay) {
        tokens.bayGio = tokens.bayGio.plusSeconds(giay);
    }

    private void biCoiLaLo(String token) {
        assertThatThrownBy(() -> doi(token)).hasFieldOrPropertyWithValue("code", "identity.phien_bi_dung_lai");
        assertThat(tokens.conSong()).as("mọi phiên của người này đã chết").isEmpty();
        assertThat(nhatKy.hanhDong).contains("REFRESH_TOKEN_REUSE_DETECTED");
    }
}
