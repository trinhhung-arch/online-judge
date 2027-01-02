package dev.oj.identity.application;

import dev.oj.identity.application.port.UserRepository;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.security.AuthorizationException;
import dev.oj.platform.security.TwoFactorGate;
import org.springframework.stereotype.Component;

@Component
public class DatabaseTwoFactorGate implements TwoFactorGate {

    private final UserRepository users;
    private final TotpChecker checker;
    private final boolean batBuoc;

    public DatabaseTwoFactorGate(UserRepository users, TotpChecker checker, AppProperties properties) {
        this.users = users;
        this.checker = checker;
        this.batBuoc = properties.auth().requireAdminTwoFactor();
    }

    @Override
    public boolean duocDungQuyenAdmin(long userId) {
        // Vừa mất quyền mà token còn hạn 15 phút thì kịp dựng một ADMIN khác, và quyền ấy ở lại mãi.
        users.timCredentialsTheoId(userId)
                .filter(u -> u.role().isAdmin() && u.status().canLogIn())
                .orElseThrow(AuthorizationException::taiKhoanDaDoi);
        return !batBuoc || checker.dangBat(userId);
    }
}
