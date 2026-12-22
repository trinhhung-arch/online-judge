package dev.oj.identity.application;

import dev.oj.identity.application.port.PasswordHasher;
import dev.oj.identity.application.port.UserRepository;
import dev.oj.identity.domain.IdentityException;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.config.AuthProperties;
import dev.oj.platform.security.DemTocDo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class PasswordChecker {

    private static final Logger log = LoggerFactory.getLogger(PasswordChecker.class);

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final DemTocDo dem;
    private final AuthProperties auth;

    public PasswordChecker(UserRepository users, PasswordHasher hasher, DemTocDo dem,
                           AppProperties properties) {
        this.users = users;
        this.hasher = hasher;
        this.dem = dem;
        this.auth = properties.auth();
    }

    public void kiem(long userId, String matKhau) {
        demLuotThu(userId);
        var c = users.timCredentialsTheoId(userId)
                .orElseThrow(IdentityException::khongTimThayNguoiDung);
        if (!hasher.khop(matKhau == null ? "" : matKhau, c.passwordHash())) {
            throw IdentityException.saiMatKhauCu();
        }
    }

    private void demLuotThu(long userId) {
        long luot;
        try {
            luot = dem.tang("mk:" + userId, auth.passwordCheckWindow());
        } catch (RuntimeException e) {
            log.warn("Không đếm được lượt thử mật khẩu của user {}: {}. Vẫn kiểm mật khẩu, "
                    + "chỉ mất phần đếm.", userId, e.toString());
            return;
        }
        if (luot > auth.passwordCheckMax()) {
            throw IdentityException.thuMatKhauQuaNhieu(userId, auth.passwordCheckWindow());
        }
    }
}
