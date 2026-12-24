package dev.oj.it;

import dev.oj.identity.application.SessionIssuer;
import dev.oj.identity.application.usecase.AnonymizeAccountUseCase;
import dev.oj.identity.application.usecase.ChangePasswordUseCase;
import dev.oj.identity.application.usecase.LoginUseCase;
import dev.oj.identity.application.usecase.ManageUserUseCase;
import dev.oj.identity.application.usecase.RefreshSessionUseCase;
import dev.oj.identity.application.usecase.TwoFactorUseCase;
import dev.oj.identity.domain.MaTotp;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ThuHoiPhienChenNhauIT extends PostgresIT {

    private static final String MAT_KHAU_MOI = "mat-khau-moi-456";
    private static final String MAY = "it-trinh-duyet";
    private static final String IP = "203.0.113.61";

    @Autowired LoginUseCase dangNhap;
    @Autowired RefreshSessionUseCase lamMoi;
    @Autowired ChangePasswordUseCase doiMatKhau;
    @Autowired TwoFactorUseCase haiLop;
    @Autowired ManageUserUseCase quanLy;
    @Autowired AnonymizeAccountUseCase anDanh;

    enum ThuHoi {
        DOI_MAT_KHAU, BAT_HAI_LOP, DOI_VAI_TRO, VO_HIEU_HOA, AN_DANH_HOA, TRINH_LAI_TOKEN_DA_XOAY_VONG
    }

    private final CountDownLatch daToi = new CountDownLatch(1);
    private final AtomicBoolean diTiep = new AtomicBoolean();
    private String tokenDaXoayVong;

    @AfterEach
    void huyDiemHen() {
        DiemHenSql.huyHet();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(ThuHoi.class)
    @DisplayName("★ FR-AUTH-04 · thu hồi mọi phiên gặp một lượt làm mới đang dở → chờ lượt ấy xong, rồi thu hồi cả phiên nó vừa phát")
    void lam_moi_dang_do(ThuHoi viec) throws Exception {
        tokenDaXoayVong = dangNhapBangMatKhauCu().refreshToken();
        String dangDung = lamMoi.thucHien(tokenDaXoayVong, MAY, IP).refreshToken();

        var lamMoiDo = dungTruoc("SET replaced_by_id", () -> lamMoi.thucHien(dangDung, MAY, IP));
        ketQua(chenVaoRoiTha(() -> thuHoi(viec)));

        khongConPhienNao(ketQua(lamMoiDo).refreshToken());
    }

    @Test
    @DisplayName("★ FR-AUTH-02 · làm mới phiên giữa lúc đang đổi mật khẩu → chờ đổi xong rồi báo hết phiên, không coi là token bị lộ")
    void lam_moi_giua_luc_doi_mat_khau() throws Exception {
        String dangDung = dangNhapBangMatKhauCu().refreshToken();

        var doiDo = dungTruoc("WHERE user_id = ? AND revoked_at IS NULL", () -> {
            thuHoi(ThuHoi.DOI_MAT_KHAU);
            return null;
        });
        var lamMoiDo = chenVaoRoiTha(() -> lamMoi.thucHien(dangDung, MAY, IP));
        ketQua(doiDo);

        assertThatThrownBy(() -> ketQua(lamMoiDo)).cause()
                .hasFieldOrPropertyWithValue("code", "identity.phien_khong_hop_le");
        assertThat(soPhienSong()).isZero();
        assertThat(jdbc.sql("""
                SELECT count(*)::int FROM audit_log WHERE action = 'REFRESH_TOKEN_REUSE_DETECTED'
                """).query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("★ FR-AUTH-04 · đổi mật khẩu gặp một lượt đăng nhập đang phát phiên → chờ lượt ấy xong, rồi thu hồi cả phiên nó vừa phát")
    void dang_nhap_dang_phat_phien() throws Exception {
        var dangNhapDo = dungTruoc("INSERT INTO refresh_tokens", this::dangNhapBangMatKhauCu);
        ketQua(chenVaoRoiTha(() -> thuHoi(ThuHoi.DOI_MAT_KHAU)));

        khongConPhienNao(ketQua(dangNhapDo).refreshToken());
    }

    @Test
    @DisplayName("★ FR-AUTH-04 · mật khẩu đổi xong trong lúc lượt đăng nhập còn dở → lượt ấy được xét theo mật khẩu mới: 401, tính là một lượt sai")
    void dang_nhap_xet_theo_mat_khau_moi() throws Exception {
        var dangNhapDo = dungTruoc("FROM user_two_factor", this::dangNhapBangMatKhauCu);
        thuHoi(ThuHoi.DOI_MAT_KHAU);
        diTiep.set(true);

        assertThatThrownBy(() -> ketQua(dangNhapDo)).cause()
                .hasFieldOrPropertyWithValue("code", "identity.sai_thong_tin");
        assertThat(soPhienSong()).isZero();
        assertThat(jdbc.sql("SELECT succeeded FROM login_attempts").query(Boolean.class).list())
                .containsExactly(false);
    }

    private SessionIssuer.Session dangNhapBangMatKhauCu() {
        return dangNhap.thucHien("dev", MAT_KHAU_DEV, MAY, IP, null);
    }

    private void thuHoi(ThuHoi viec) {
        switch (viec) {
            case DOI_MAT_KHAU -> nhuDev(() -> doiMatKhau.thucHien(MAT_KHAU_DEV, MAT_KHAU_MOI));
            case BAT_HAI_LOP -> nhuDev(() -> haiLop.xacNhan(MaTotp.luc(
                    haiLop.batDau(MAT_KHAU_DEV).secretBase32(), Instant.now().getEpochSecond())));
            case DOI_VAI_TRO -> AdminHaiLop.lam(() -> quanLy.doiVaiTro(USER_ID, Role.SETTER));
            case VO_HIEU_HOA -> AdminHaiLop.lam(() -> quanLy.datHoatDong(USER_ID, false));
            case AN_DANH_HOA -> AdminHaiLop.lam(() -> anDanh.thucHien(USER_ID));
            case TRINH_LAI_TOKEN_DA_XOAY_VONG ->
                    assertThatThrownBy(() -> lamMoi.thucHien(tokenDaXoayVong, MAY, IP))
                            .hasFieldOrPropertyWithValue("code", "identity.phien_bi_dung_lai");
        }
    }

    private static void nhuDev(Runnable viec) {
        try (var dev = GiaLapDanhTinh.dongVai(USER_ID, "dev", Role.USER)) {
            viec.run();
        }
    }

    private CompletableFuture<SessionIssuer.Session> dungTruoc(
            String cauSql, Supplier<SessionIssuer.Session> viec) throws InterruptedException {
        var dangDo = CompletableFuture.supplyAsync(() -> {
            DiemHenSql.hen(Thread.currentThread(), cauSql, daToi, diTiep::get);
            return viec.get();
        });
        assertThat(daToi.await(DiemHenSql.TRAN_CHO.toMillis(), TimeUnit.MILLISECONDS))
                .as("không tới câu SQL «%s»", cauSql).isTrue();
        return dangDo;
    }

    /** Thả lượt đang dừng khi {@code viec} đã phải chờ nó, hoặc đã chạy xong mà không cần chờ. */
    private CompletableFuture<Void> chenVaoRoiTha(Runnable viec) {
        var chen = CompletableFuture.runAsync(viec);
        DiemHenSql.cho(() -> chen.isDone() || coLuotChoGiaoDichKhac());
        diTiep.set(true);
        return chen;
    }

    private static <T> T ketQua(CompletableFuture<T> viec) throws Exception {
        return viec.get(DiemHenSql.TRAN_CHO.multipliedBy(3).toMillis(), TimeUnit.MILLISECONDS);
    }

    private void khongConPhienNao(String tokenVuaPhat) {
        assertThat(soPhienSong()).as("số phiên còn sống").isZero();
        assertThatThrownBy(() -> lamMoi.thucHien(tokenVuaPhat, MAY, IP))
                .hasFieldOrPropertyWithValue("code", "identity.phien_khong_hop_le");
    }

    private int soPhienSong() {
        return jdbc.sql("""
                SELECT count(*)::int FROM refresh_tokens WHERE user_id = :id AND revoked_at IS NULL
                """).param("id", USER_ID).query(Integer.class).single();
    }

    private boolean coLuotChoGiaoDichKhac() {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE wait_event = 'transactionid')
                """).query(Boolean.class).single();
    }
}
