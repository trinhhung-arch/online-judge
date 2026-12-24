package dev.oj.identity.application.usecase;

import dev.oj.identity.application.PasswordChecker;
import dev.oj.identity.application.port.PasswordHasher;
import dev.oj.identity.application.port.RefreshTokenRepository;
import dev.oj.identity.application.port.UserRepository;
import dev.oj.identity.domain.PasswordPolicy;
import dev.oj.platform.audit.AuditLog;
import dev.oj.platform.security.CurrentUserProvider;
import dev.oj.platform.security.RequiresRole;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;

@RequiresRole
@Service
public class ChangePasswordUseCase {

    private final CurrentUserProvider currentUser;
    private final UserRepository users;
    private final PasswordHasher hasher;
    private final PasswordChecker matKhauDung;
    private final RefreshTokenRepository refreshTokens;
    private final AuditLog auditLog;
    private final TransactionTemplate tx;

    public ChangePasswordUseCase(CurrentUserProvider currentUser, UserRepository users,
                                 PasswordHasher hasher, PasswordChecker matKhauDung,
                                 RefreshTokenRepository refreshTokens, AuditLog auditLog,
                                 @Qualifier("appTransactionManager") PlatformTransactionManager txManager) {
        this.currentUser = currentUser;
        this.users = users;
        this.hasher = hasher;
        this.matKhauDung = matKhauDung;
        this.refreshTokens = refreshTokens;
        this.auditLog = auditLog;
        this.tx = new TransactionTemplate(txManager);
    }

    public void thucHien(String matKhauCu, String matKhauMoi) {
        long userId = currentUser.current().id();
        PasswordPolicy.kiemTra(matKhauMoi);
        matKhauDung.kiem(userId, matKhauCu);

        String bamMoi = hasher.bam(matKhauMoi);
        int daThuHoi = tx.execute(status -> {
            users.doiMatKhau(userId, bamMoi);
            return refreshTokens.thuHoiTatCa(userId, "đổi mật khẩu (FR-AUTH-04)");
        });
        auditLog.ghi("PASSWORD_CHANGED", "user", userId,
                Map.of("soPhienDaThuHoi", daThuHoi));
    }
}
