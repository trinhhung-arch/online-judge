package dev.oj.identity.application;

import dev.oj.identity.application.port.EmailSender;
import dev.oj.identity.application.port.EmailVerificationRepository;
import dev.oj.identity.domain.IdentityException;
import dev.oj.identity.domain.MaXacMinhEmail;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.config.EmailVerificationProperties;
import dev.oj.platform.security.DemTocDo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;

@Service
public class EmailVerificationIssuer {

    private static final Logger log = LoggerFactory.getLogger(EmailVerificationIssuer.class);

    private final EmailVerificationRepository maXacMinh;
    private final EmailSender emailSender;
    private final EmailVerificationProperties properties;
    private final Clock clock;
    private final DemTocDo dem;

    public EmailVerificationIssuer(EmailVerificationRepository maXacMinh, EmailSender emailSender,
                                   AppProperties app, Clock clock, DemTocDo dem) {
        this.maXacMinh = maXacMinh;
        this.emailSender = emailSender;
        this.properties = app.auth().emailVerification();
        this.clock = clock;
        this.dem = dem;
    }

    public void phatVaGui(long userId, String email, String tenHienThi) {
        if (!properties.enabled()) {
            return;
        }
        if (vuaGui(userId)) {
            throw IdentityException.guiLaiQuaNhanh(properties.resendCooldown());
        }

        maXacMinh.huyMaCu(userId);

        MaXacMinhEmail ma = MaXacMinhEmail.sinh();
        maXacMinh.luu(userId, ma.sha256Hex(), clock.instant().plus(properties.ttl()));

        emailSender.guiMaXacMinh(email, tenHienThi, ma.giaTriTho(), properties.ttl().toMinutes());
    }

    private boolean vuaGui(long userId) {
        try {
            return dem.tang("thu:" + userId, properties.resendCooldown()) > 1;
        } catch (RuntimeException e) {
            log.warn("Không đếm được nhịp gửi thư của user {}: {}. Cho gửi — khoảng chờ theo mã "
                    + "đang sống trong DB vẫn còn.", userId, e.toString());
            return false;
        }
    }
}
