package dev.oj.it;

import dev.oj.identity.application.TotpChecker;
import dev.oj.identity.application.port.EmailVerificationRepository;
import dev.oj.identity.application.port.SecretCipher;
import dev.oj.identity.application.usecase.ConfirmEmailUseCase;
import dev.oj.identity.application.usecase.LoginUseCase;
import dev.oj.identity.domain.IdentityException;
import dev.oj.identity.domain.MaXacMinhEmail;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DoMaSongSongIT extends PostgresIT {

    private static final int SO_LUOT = 40;
    private static final String IP = "203.0.113.77";
    private static final String MA_EMAIL = "135790";

    @Autowired LoginUseCase dangNhap;
    @Autowired ConfirmEmailUseCase xacNhanEmail;
    @Autowired EmailVerificationRepository maXacMinh;
    @Autowired TotpChecker haiLop;
    @Autowired SecretCipher cipher;

    @Test
    @DisplayName("★ BM-96 · 40 lượt đoán mật khẩu cùng lúc từ một IP → lượt nào được kiểm cũng để lại một dòng đếm, và hết đợt thì IP bị khoá: gõ đúng cũng không vào")
    void doan_mat_khau_song_song() throws Exception {
        List<String> ma = cungLuc(i -> dangNhap.thucHien("dev", "doan-mo-" + i, "it", IP, null));

        long duocKiem = ma.stream().filter("identity.sai_thong_tin"::equals).count();
        assertThat(ma).as("không lượt nào lọt, không lượt nào hỏng vì lý do lạ")
                .allMatch(m -> List.of("identity.sai_thong_tin", "identity.khoa_tam", "identity.he_thong_ban").contains(m));
        assertThat(jdbc.sql("SELECT count(*) FROM login_attempts WHERE NOT succeeded").query(Long.class).single())
                .isEqualTo(duocKiem);
        for (int i = 0; i < 5; i++) {
            maLoi(() -> dangNhap.thucHien("dev", "doan-not", "it", IP, null));
        }
        assertThatThrownBy(() -> dangNhap.thucHien("dev", MAT_KHAU_DEV, "it", IP, null))
                .hasFieldOrPropertyWithValue("code", "identity.khoa_tam");
    }

    @Test
    @DisplayName("★ BM-97 · 40 lượt đoán mã email cùng lúc → đúng 5 lượt được ghi rồi mã chết; mã ĐÚNG gõ sau đó cũng hỏng, email không được xác minh")
    void doan_ma_email_song_song() throws Exception {
        long id = maXacMinh.luu(USER_ID, MaXacMinhEmail.bam(MA_EMAIL), Instant.now().plus(Duration.ofMinutes(30)));

        List<String> ma = cungLuc(i -> xacNhanBangDev("%06d".formatted(i)));

        assertThat(ma).allMatch(m -> m.startsWith("identity.ma_xac_minh"));
        assertThat(jdbc.sql("SELECT attempts FROM email_verifications WHERE id = :id").param("id", id)
                .query(Integer.class).single()).isEqualTo(5);
        assertThat(maLoi(() -> xacNhanBangDev(MA_EMAIL))).isEqualTo("identity.ma_xac_minh_sai");
        assertThat(jdbc.sql("SELECT email_verified_at IS NULL FROM users WHERE id = :id").param("id", USER_ID)
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    @DisplayName("★ BM-98 · 40 lượt đoán mã hai lớp cùng lúc → tài khoản bị khoá bước hai; không lượt sai nào bị đếm sót vì ghi đè nhau")
    void doan_ma_hai_lop_song_song() throws Exception {
        jdbc.sql("""
                INSERT INTO user_two_factor (user_id, secret_enc, enabled, confirmed_at)
                VALUES (:id, :bi, TRUE, now())
                """).param("id", USER_ID).param("bi", cipher.maHoa("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")).update();

        List<String> ma = cungLuc(i -> {
            haiLop.kiem(USER_ID, "sai-" + i);
            return null;
        });

        assertThat(ma).allMatch(m -> List.of("identity.totp_sai", "identity.hai_lop_tam_khoa").contains(m));
        assertThat(maLoi(() -> {
            haiLop.kiem(USER_ID, "sai-nua");
            return null;
        })).isEqualTo("identity.hai_lop_tam_khoa");
    }

    @Test
    @DisplayName("★ BM-107 · dò tài khoản bằng đồng hồ: tên không có thật, tài khoản bị khoá, tài khoản đã xoá → gõ sai mật khẩu tốn ít nhất nửa thời gian của tên có thật")
    void thoi_gian_khong_to_cao_tai_khoan() {
        jdbc.sql("""
                INSERT INTO users (handle, display_name, password_hash, status)
                SELECT 'bi-khoa', 'x', password_hash, 'DISABLED' FROM users WHERE id = :id
                """).param("id", USER_ID).update();
        jdbc.sql("INSERT INTO users (handle, display_name, status) VALUES ('da-xoa', 'x', 'ANONYMIZED')").update();
        trungViMs("dev", 1);
        long coThat = trungViMs("dev", 10);

        assertThat(trungViMs("khong-co-ai-ten-nay", 20)).isGreaterThan(coThat / 2);
        assertThat(trungViMs("bi-khoa", 30)).isGreaterThan(coThat / 2);
        assertThat(trungViMs("da-xoa", 40)).isGreaterThan(coThat / 2);
    }

    private long trungViMs(String ten, int ipDau) {
        return IntStream.range(0, 5).mapToLong(i -> {
            long t0 = System.nanoTime();
            assertThat(maLoi(() -> dangNhap.thucHien(ten, "doan-mo", "it", "198.51.100." + (ipDau + i), null)))
                    .isEqualTo("identity.sai_thong_tin");
            return (System.nanoTime() - t0) / 1_000_000;
        }).sorted().skip(2).findFirst().orElseThrow();
    }

    private Object xacNhanBangDev(String ma) {
        try (var danhTinh = GiaLapDanhTinh.dongVai(USER_ID, "dev", Role.USER)) {
            xacNhanEmail.thucHien(ma);
            return null;
        }
    }

    private interface Luot {
        Object chay(int thu) throws Exception;
    }

    private static List<String> cungLuc(Luot luot) throws Exception {
        var vach = new CyclicBarrier(SO_LUOT);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var viec = IntStream.range(0, SO_LUOT).mapToObj(i -> pool.submit(() -> {
                vach.await();
                return maLoi(() -> luot.chay(i));
            })).toList();
            return viec.stream().map(f -> {
                try {
                    return f.get();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }).toList();
        }
    }

    private static String maLoi(Callable<?> viec) {
        try {
            viec.call();
            return "LỌT";
        } catch (IdentityException e) {
            return e.code();
        } catch (Exception e) {
            return e.toString();
        }
    }
}
