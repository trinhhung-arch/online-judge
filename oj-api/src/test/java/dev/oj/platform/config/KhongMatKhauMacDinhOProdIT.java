package dev.oj.platform.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KhongMatKhauMacDinhOProdIT {

    @Test
    @DisplayName("★ BM-119 · kho dựng bằng script của repo thì qua; role nào còn mật khẩu từng công khai thì API từ chối chạy và gọi đúng tên role ấy")
    void kho_con_mat_khau_cong_khai() throws Exception {
        try (PostgreSQLContainer pg = khoTheoScript()) {
            JdbcClient chu = chuKho(pg);

            assertThat(chu.sql("SELECT rolname FROM pg_authid WHERE rolcanlogin AND rolpassword IS NULL ORDER BY 1")
                    .query(String.class).list()).containsExactly("oj_app", "oj_migrator");
            khongChan(pg);

            for (String role : new String[]{"oj_app", "oj_migrator"}) {
                datMatKhau(chu, role, KhongMatKhauMacDinhOProd.ROLE_CUA_KHO.get(role));
                assertThatThrownBy(() -> KhongMatKhauMacDinhOProd.kiemKho(pg.getJdbcUrl()))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("[" + role + "]")
                        .hasMessageNotContaining(KhongMatKhauMacDinhOProd.ROLE_CUA_KHO.get(role));
                datMatKhau(chu, role, null);
                khongChan(pg);
            }
        }
    }

    @Test
    @DisplayName("kho không hỏi mật khẩu (trust), hoặc không trả lời → không chặn khởi động: đổi mật khẩu không chữa được hai chuyện ấy")
    void kho_khong_hoi_mat_khau() {
        String url;
        try (PostgreSQLContainer pg = new PostgreSQLContainer("postgres:16-alpine").withUsername("ojuser")
                .withEnv("POSTGRES_HOST_AUTH_METHOD", "trust")) {
            pg.start();
            url = pg.getJdbcUrl();
            assertThatCode(() -> new DriverManagerDataSource(pg.getJdbcUrl(), "ojuser", "sai").getConnection().close())
                    .as("kho này phải nhận cả mật khẩu sai, không thì ca này không đo gì").doesNotThrowAnyException();
            khongChan(pg);
        }
        assertThatCode(() -> KhongMatKhauMacDinhOProd.kiemKho(url)).doesNotThrowAnyException();
    }

    /** Flyway đứng trước: phép kiểm không tự chen lên thì Flyway chạy xong rồi mới tới nó, như ở ứng dụng thật. */
    @Import({FlywayAutoConfiguration.class, KhongMatKhauMacDinhOProd.class})
    static class FlywayDungTruoc {
    }

    @Test
    @DisplayName("bị từ chối thì kho còn nguyên, Flyway chưa tạo bảng nào; xoá mật khẩu cũ đi thì chạy bình thường")
    void tu_choi_truoc_khi_flyway_cham_vao_kho() {
        try (PostgreSQLContainer pg = khoTheoScript()) {
            JdbcClient chu = chuKho(pg);
            ApplicationContextRunner api = new ApplicationContextRunner()
                    .withUserConfiguration(FlywayDungTruoc.class)
                    .withPropertyValues(KhongMatKhauMacDinhOProd.MAC_DINH.keySet().stream()
                            .map(khoa -> khoa + "=" + pg.getPassword()).toArray(String[]::new))
                    .withPropertyValues("spring.profiles.active=prod", "spring.flyway.user=ojuser",
                            "spring.flyway.url=" + pg.getJdbcUrl(), "oj.datasource.app.jdbc-url=" + pg.getJdbcUrl());

            datMatKhau(chu, "oj_app", KhongMatKhauMacDinhOProd.ROLE_CUA_KHO.get("oj_app"));
            api.run(c -> assertThat(c).getFailure().rootCause().hasMessageContaining("[oj_app]"));
            assertThat(soBang(chu)).isZero();

            datMatKhau(chu, "oj_app", null);
            api.run(c -> assertThat(c).hasNotFailed());
            assertThat(soBang(chu)).isPositive();
        }
    }

    private static PostgreSQLContainer khoTheoScript() {
        PostgreSQLContainer pg = new PostgreSQLContainer("postgres:16-alpine").withUsername("ojuser")
                .withCopyFileToContainer(MountableFile.forHostPath("../infra/postgres/init/01-roles.sql"),
                        "/docker-entrypoint-initdb.d/01-roles.sql");
        pg.start();
        return pg;
    }

    private static JdbcClient chuKho(PostgreSQLContainer pg) {
        return JdbcClient.create(new DriverManagerDataSource(pg.getJdbcUrl(), "ojuser", pg.getPassword()));
    }

    private static long soBang(JdbcClient chu) {
        return chu.sql("SELECT count(*) FROM pg_tables WHERE schemaname = 'public'").query(Long.class).single();
    }

    private static void khongChan(PostgreSQLContainer pg) {
        assertThatCode(() -> KhongMatKhauMacDinhOProd.kiemKho(pg.getJdbcUrl())).doesNotThrowAnyException();
    }

    private static void datMatKhau(JdbcClient chu, String role, String matKhau) {
        chu.sql(chu.sql("SELECT format('ALTER ROLE %I PASSWORD %L', :role, CAST(:matKhau AS text))")
                .param("role", role).param("matKhau", matKhau).query(String.class).single()).update();
    }
}
