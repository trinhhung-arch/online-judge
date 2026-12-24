package dev.oj.identity.application.usecase;

import dev.oj.identity.application.SessionIssuer;
import dev.oj.identity.application.port.RefreshTokenRepository;
import dev.oj.identity.application.port.UserRepository;
import dev.oj.identity.domain.Credentials;
import dev.oj.identity.domain.IdentityException;
import dev.oj.identity.domain.RefreshToken;
import dev.oj.identity.domain.RefreshTokenSecret;
import dev.oj.platform.audit.AuditLog;
import dev.oj.platform.security.PublicAccess;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Map;

@PublicAccess("Chính refresh token là thứ xác thực — đòi access token ở đây thì không ai làm "
        + "mới được sau khi access token hết hạn, tức là đúng lúc cần đến nó nhất.")
@Service
public class RefreshSessionUseCase {

    private static final String LY_DO_XOAY_VONG = "xoay vòng";

    private final RefreshTokenRepository refreshTokens;
    private final UserRepository users;
    private final SessionIssuer sessions;
    private final AuditLog auditLog;
    private final Clock clock;

    public RefreshSessionUseCase(RefreshTokenRepository refreshTokens, UserRepository users,
                                 SessionIssuer sessions, AuditLog auditLog, Clock clock) {
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.sessions = sessions;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    @Transactional(noRollbackFor = IdentityException.class)
    public SessionIssuer.Session thucHien(String tokenTho, String userAgent, String clientIp) {
        if (tokenTho == null || tokenTho.isBlank()) {
            throw IdentityException.phienKhongHopLe();
        }
        String bam = RefreshTokenSecret.bam(tokenTho);
        RefreshToken token = refreshTokens.timTheoBam(bam)
                .orElseThrow(IdentityException::phienKhongHopLe);
        Credentials nguoiDung = users.khoaDong(token.userId())
                .orElseThrow(IdentityException::phienKhongHopLe);

        if (token.daThuHoi()) {
            throw tuChoiTokenDaThuHoi(token);
        }
        if (token.daHetHan(clock.instant())) {
            throw IdentityException.phienKhongHopLe();
        }
        if (!nguoiDung.status().canLogIn()) {
            throw IdentityException.phienKhongHopLe();
        }

        if (!refreshTokens.thuHoi(token.id(), LY_DO_XOAY_VONG, null)) {
            // Một request khác vừa thu hồi nó: đọc lại mới biết là xoay vòng, hay đăng xuất, đổi mật khẩu.
            throw tuChoiTokenDaThuHoi(refreshTokens.timTheoBam(bam).orElse(token));
        }
        return sessions.phat(nguoiDung.userId(), nguoiDung.handle(), nguoiDung.role(),
                userAgent, clientIp, token.id());
    }

    // Chỉ token ĐÃ ĐỔI LẤY TOKEN MỚI mà còn được gửi lại mới cho thấy có hai bản sao. Token chết vì đổi
    // mật khẩu, đăng xuất, đổi vai trò thì chủ nó gửi lại là chuyện thường: một trang cũ còn mở ở máy khác.
    private IdentityException tuChoiTokenDaThuHoi(RefreshToken token) {
        if (!token.daXoayVong()) {
            return IdentityException.phienKhongHopLe();
        }
        int daThuHoi = refreshTokens.thuHoiTatCa(token.userId(),
                "nghi ngờ token bị đánh cắp — một token đã xoay vòng được trình lại");
        auditLog.ghi("REFRESH_TOKEN_REUSE_DETECTED", "user", token.userId(),
                Map.of("soPhienDaThuHoi", daThuHoi, "tokenId", token.id()));
        return IdentityException.phienBiDungLai();
    }
}
