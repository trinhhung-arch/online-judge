package dev.oj.identity.application.usecase;

import dev.oj.identity.application.SessionIssuer;
import dev.oj.identity.application.TotpChecker;
import dev.oj.identity.application.port.LoginAttemptRepository;
import dev.oj.identity.application.port.LoginRateLimiter;
import dev.oj.identity.application.port.PasswordHasher;
import dev.oj.identity.application.port.UserRepository;
import dev.oj.identity.domain.Credentials;
import dev.oj.identity.domain.IdentityException;
import dev.oj.identity.domain.User;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.security.ClientIp;
import dev.oj.platform.security.PublicAccess;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@PublicAccess("Đăng nhập là cách người dùng LẤY token — đòi token ở đây là một vòng lặp vô tận.")
@Service
public class LoginUseCase {

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final LoginAttemptRepository attempts;
    private final TotpChecker totp;
    private final LoginRateLimiter gioiHan;
    private final SessionIssuer sessions;
    private final AppProperties properties;
    private final Clock clock;
    private final TransactionTemplate tx;

    public LoginUseCase(UserRepository users, PasswordHasher hasher,
                        LoginAttemptRepository attempts, SessionIssuer sessions,
                        AppProperties properties, Clock clock, TotpChecker totp,
                        LoginRateLimiter gioiHan,
                        @Qualifier("appTransactionManager") PlatformTransactionManager txManager) {
        this.users = users;
        this.hasher = hasher;
        this.attempts = attempts;
        this.totp = totp;
        this.gioiHan = gioiHan;
        this.sessions = sessions;
        this.properties = properties;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
    }

    public SessionIssuer.Session thucHien(String handleHoacEmail, String matKhau,
                                          String userAgent, String clientIp, String maHaiLop) {
        kiemKhoa(clientIp);

        Optional<Credentials> tim = handleHoacEmail == null
                ? Optional.empty()
                : users.timCredentials(User.chuanHoaHandle(handleHoacEmail));

        String bamDaLuu = tim.map(Credentials::passwordHash).orElse(null);
        boolean khop = hasher.khop(matKhau == null ? "" : matKhau, bamDaLuu);

        boolean matKhauDung = khop && tim.isPresent() && tim.get().coTheDangNhap();
        if (!matKhauDung) {
            throw tuChoi(handleHoacEmail, clientIp);
        }

        Credentials c = tim.get();

        boolean coHaiLop = totp.dangBat(c.userId());
        if (coHaiLop) {
            if (maHaiLop == null || maHaiLop.isBlank()) {
                throw IdentityException.canTotp();
            }
            try {
                totp.kiem(c.userId(), maHaiLop);
            } catch (IdentityException e) {
                attempts.ghiNhan(handleHoacEmail, clientIp, false);
                khoaNeuQuaNhieu(clientIp);
                throw e;
            }
        }

        gioiHan.kiemVaGhiNhan(c.userId());

        Optional<SessionIssuer.Session> phien = tx.execute(status -> khoaVaKiemLai(c, coHaiLop)
                .map(moi -> {
                    attempts.ghiNhan(handleHoacEmail, clientIp, true);
                    return sessions.phat(moi.userId(), moi.handle(), moi.role(), userAgent, clientIp, null);
                }));
        return phien.orElseThrow(() -> tuChoi(handleHoacEmail, clientIp));
    }

    // BCrypt chạy ngoài giao dịch, nên từ lúc đối chiếu tới lúc phát phiên tài khoản có thể đã đổi.
    private Optional<Credentials> khoaVaKiemLai(Credentials daKiem, boolean daQuaHaiLop) {
        Optional<Credentials> moi = users.khoaDong(daKiem.userId())
                .filter(c -> c.coTheDangNhap() && c.passwordHash().equals(daKiem.passwordHash()));
        if (moi.isPresent() && !daQuaHaiLop && totp.dangBat(daKiem.userId())) {
            throw IdentityException.canTotp();
        }
        return moi;
    }

    private IdentityException tuChoi(String handleHoacEmail, String clientIp) {
        attempts.ghiNhan(handleHoacEmail, clientIp, false);
        khoaNeuQuaNhieu(clientIp);
        return IdentityException.saiThongTinDangNhap();
    }

    private void kiemKhoa(String clientIp) {
        Instant bayGio = clock.instant();
        attempts.khoaToi(clientIp)
                .filter(toi -> toi.isAfter(bayGio))
                .ifPresent(toi -> {
                    throw IdentityException.daKhoaTam(Duration.between(bayGio, toi));
                });
    }

    private void khoaNeuQuaNhieu(String clientIp) {
        var auth = properties.auth();
        Instant bayGio = clock.instant();
        String dai = ClientIp.khoaGioiHan(clientIp);
        int soLanSai = attempts.demThatBaiTu(dai, bayGio.minus(auth.loginWindow()));
        if (soLanSai >= auth.maxLoginFailures()) {
            attempts.khoa(dai, bayGio.plus(auth.lockout()),
                    "vượt ngưỡng đăng nhập sai (FR-AUTH-08)");
        }
    }
}
