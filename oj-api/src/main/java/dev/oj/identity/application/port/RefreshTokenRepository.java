package dev.oj.identity.application.port;

import dev.oj.identity.domain.RefreshToken;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * {@code luu}, {@code thuHoiTokenThayThe} và {@code thuHoiTatCa} chạy trong giao dịch đã giữ
 * {@link UserRepository#khoaDong}.
 */
public interface RefreshTokenRepository {

    long luu(long userId, String tokenSha256, Instant phatLuc, Instant hetHan,
             String userAgent, String clientIp);

    Optional<RefreshToken> timTheoBam(String tokenSha256);

    boolean thuHoi(long tokenId, String lyDo, Long thayTheBoiId);

    /**
     * Thu hồi token đã thay cho {@code tokenId}, chỉ khi lượt đổi chưa quá {@code anHan} và token ấy
     * chưa ai dùng. Trả id của nó; rỗng nghĩa là không đổi gì.
     */
    Optional<Long> thuHoiTokenThayThe(long tokenId, Duration anHan, String lyDo);

    void ganThayThe(long tokenId, long thayTheBoiId);

    int thuHoiTatCa(long userId, String lyDo);
}
