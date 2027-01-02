package dev.oj.platform.config;

import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

/** Là FlywayConfigurationCustomizer chỉ để được dựng trước Flyway: đã từ chối chạy thì kho phải còn nguyên. */
@Component
@Profile("prod")
public class KhongMatKhauMacDinhOProd implements FlywayConfigurationCustomizer {

    static final Map<String, String> MAC_DINH = new TreeMap<>(Map.of(
            "oj.datasource.app.password", "ojpass",
            "oj.datasource.judge.password", "ojpass",
            "spring.flyway.password", "ojpass",
            "spring.rabbitmq.password", "ojpass",
            "OJ_MINIO_SECRET_KEY", "ojminio123",
            "spring.data.redis.password", ""));

    /** Mật khẩu từng nằm trong repo. Kho dựng hồi ấy vẫn giữ chúng, kể cả ở role mà API không dùng. */
    static final Map<String, String> ROLE_CUA_KHO = new TreeMap<>(Map.of(
            "ojuser", "ojpass", "oj_app", "ojapp", "oj_migrator", "ojmigrator"));

    public KhongMatKhauMacDinhOProd(Environment env) {
        kiem(env::getProperty);
        kiemKho(env.getProperty("oj.datasource.app.jdbc-url"));
    }

    @Override
    public void customize(FluentConfiguration flyway) {
        // Không chỉnh gì: constructor đã kiểm xong.
    }

    static void kiem(UnaryOperator<String> doc) {
        List<String> yeu = new ArrayList<>();
        MAC_DINH.forEach((khoa, macDinh) -> {
            String v = doc.apply(khoa);
            if (v == null || v.isBlank() || v.equals(macDinh)) {
                yeu.add(khoa);
            }
        });
        if (!yeu.isEmpty()) {
            throw new IllegalStateException("Profile prod mà mật khẩu hạ tầng còn là mặc định (hoặc rỗng): "
                    + yeu + ". Đặt biến môi trường tương ứng trong .env — xem .env.example. Không có "
                    + "đường chạy tiếp: mật khẩu mặc định nằm trong repo công khai.");
        }
    }

    static void kiemKho(String url) {
        List<String> yeu = new ArrayList<>();
        ROLE_CUA_KHO.forEach((role, matKhau) -> {
            // Kho không hỏi mật khẩu (trust) thì câu nào cũng vào: đổi mật khẩu không chữa được, đừng chặn vì nó.
            if (dangNhapDuoc(url, role, matKhau) && !dangNhapDuoc(url, role, "chac-chan-sai")) {
                yeu.add(role);
            }
        });
        if (!yeu.isEmpty()) {
            throw new IllegalStateException("Role của Postgres còn mật khẩu từng nằm trong repo công khai: "
                    + yeu + ". Role nào API không dùng thì chạy ALTER ROLE <tên> PASSWORD NULL; role API đang "
                    + "dùng thì đặt mật khẩu mới rồi ghi vào .env. Câu lệnh: docs/chi-tiet.md, mục Deploy API.");
        }
    }

    private static boolean dangNhapDuoc(String url, String role, String matKhau) {
        try (var ket = DriverManager.getConnection(url, role, matKhau)) {
            return true;
        } catch (SQLException e) {
            return false;   // kho không trả lời cũng vào đây: Flyway báo ngay sau đó
        }
    }
}
