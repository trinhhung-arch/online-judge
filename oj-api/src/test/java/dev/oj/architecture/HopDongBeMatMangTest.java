package dev.oj.architecture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.io.FileSystemResource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class HopDongBeMatMangTest {

    private static final Path GOC = Path.of("..");
    private static final Path STATIC = Path.of("src", "main", "resources", "static");
    private static final Path YML_API = Path.of("src", "main", "resources", "application.yml");
    private static final Path TRIEN_KHAI = GOC.resolve("scripts/trien-khai-mac.sh");
    private static final Path KIEM_SANDBOX = GOC.resolve("scripts/kiem-sandbox.sh");

    @Test
    @DisplayName("★ BM-70 · bốn dịch vụ hạ tầng mở đúng 6 cổng, cổng nào cũng chỉ nghe 127.0.0.1 — thiếu tiền tố là cả mạng LAN vào được Postgres")
    void cong_ha_tang_chi_nghe_loopback() throws IOException {
        List<String> cong = new ArrayList<>();
        dichVu().values().forEach(dv -> danhSach(dv.get("ports")).forEach(c -> cong.add(c.toString())));

        assertThat(dichVu()).containsOnlyKeys("postgres", "redis", "rabbitmq", "minio");
        assertThat(cong).hasSize(6).allMatch(c -> c.startsWith("127.0.0.1:"));
    }

    @Test
    @DisplayName("★ BM-71 · mật khẩu hạ tầng đều là ${BIẾN:?…}: thiếu thì compose dừng, không chạy với mật khẩu mặc định")
    void mat_khau_ha_tang_bat_buoc() throws IOException {
        List<String> biMat = new ArrayList<>();
        dichVu().forEach((ten, dv) -> bang(dv.get("environment")).forEach((k, v) -> {
            if (k.matches(".*(PASS|AUTH|SECRET|ROOT_USER).*")) {
                biMat.add(k);
                assertThat(v.toString()).as("%s.%s", ten, k).matches("\\$\\{OJ_[A-Z_]+:\\?.+}");
            }
        }));

        assertThat(biMat).containsExactlyInAnyOrder("POSTGRES_PASSWORD", "REDISCLI_AUTH",
                "RABBITMQ_DEFAULT_PASS", "MINIO_ROOT_USER", "MINIO_ROOT_PASSWORD");
        assertThat(danhSach(dichVu().get("redis").get("command")).toString())
                .contains("--requirepass, ${OJ_REDIS_PASSWORD:?");
    }

    @Test
    @DisplayName("★ BM-71 · không dịch vụ nào chạy đặc quyền, dùng mạng hay PID của máy chủ, hoặc cầm docker.sock; ảnh nào cũng ghim phiên bản")
    void ha_tang_khong_dac_quyen() throws IOException {
        dichVu().forEach((ten, dv) -> {
            assertThat(dv).as(ten).doesNotContainKeys("privileged", "network_mode", "pid", "ipc", "cap_add",
                    "devices", "security_opt", "userns_mode");
            assertThat(danhSach(dv.get("volumes")).toString()).as(ten).doesNotContain("docker.sock", "/etc", "$HOME");
            assertThat(dv.get("image").toString()).as(ten).matches("[^:]+:[^:@]*\\d.*").doesNotContain(":latest");
        });
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-72 · lớp 1 (luật ingress) chặn mọi cách viết /internal và /actuator — cloudflared so trên đường dẫn đã giải mã, tìm ở bất kỳ vị trí nào")
    @ValueSource(strings = {"/internal/judge/claim", "//internal/judge/claim", "/./internal/judge/claim",
            "/api/v1/../../internal/judge/claim", "/internal;x=1/judge/claim", "/internal;/judge/claim",
            "/internal//judge/result", "/a/b/internal/judge/testdata/00", "/internal/", "/js/../internal/judge/claim",
            "/actuator", "/actuator/", "/actuator/health", "//actuator/env", "/actuator;x=1/health", "/actuator;x=1",
            "/./actuator/heapdump", "/api/../actuator/configprops"})
    void ingress_chan_cua_noi_bo(String duong) throws IOException {
        assertThat(dichCua(duong)).isEqualTo("http_status:404");
    }

    @Test
    @DisplayName("★ BM-72 · luật chặn không chặn nhầm trang, tệp tĩnh hay API nào; tên miền lạ và luật cuối đều là 404; không luật nào trỏ vào cổng 8081")
    void ingress_khong_chan_nham() throws IOException {
        List<String> congKhai = new ArrayList<>(List.of("/", "/api/v1/status", "/api/v1/internals", "/api/v1/problems/1"));
        try (Stream<Path> s = Files.walk(STATIC)) {
            s.filter(Files::isRegularFile)
                    .forEach(p -> congKhai.add("/" + STATIC.relativize(p).toString().replace('\\', '/')));
        }

        assertThat(congKhai).hasSizeGreaterThan(50)
                .allSatisfy(d -> assertThat(dichCua(d)).as(d).isEqualTo("http://localhost:8080"));
        assertThat(ingress()).extracting(l -> l.get("hostname"))
                .containsExactly("<TEN_MIEN>", "<TEN_MIEN>", "<TEN_MIEN>", null);
        assertThat(ingress().getLast()).containsOnlyKeys("service").containsEntry("service", "http_status:404");
        assertThat(ingress().toString()).doesNotContain("8081", "noTLSVerify");
    }

    @Test
    @DisplayName("★ BM-73 · oj-api và actuator chỉ nghe 127.0.0.1; actuator ở cổng riêng, chỉ mở health; không tin header chuyển tiếp, không in vết stack")
    void cau_hinh_api_khong_mo_them_cua() throws IOException {
        var yml = cauHinhApi();

        assertThat(yml.getProperty("server.address")).isEqualTo("127.0.0.1");
        assertThat(yml.getProperty("management.server.address")).isEqualTo("127.0.0.1");
        assertThat(yml.getProperty("management.server.port")).isNotNull()
                .isNotEqualTo(yml.getProperty("server.port"));
        assertThat(yml.getProperty("management.endpoints.web.exposure.include")).isEqualTo("health");
        assertThat(yml.getPropertyNames()).hasSizeGreaterThan(50).noneMatch(k -> k.matches(
                ".*(forward-headers|include-stacktrace|include-message|context-path|h2\\.console|springdoc|show-values|cors).*"));
    }

    @Test
    @DisplayName("★ BM-73 · ba khoá gốc (JWT, TOTP, cửa nội bộ) không có giá trị mặc định; bắt ADMIN bật hai lớp thì mặc định là có")
    void khoa_goc_khong_co_mac_dinh() throws IOException {
        var yml = cauHinhApi();

        for (String khoa : List.of("oj.internal.shared-secret", "oj.auth.jwt-secret", "oj.auth.totp-key")) {
            assertThat(yml.getProperty(khoa)).as(khoa).asString().matches("\\$\\{OJ_[A-Z_]+}");
        }
        assertThat(yml.getProperty("oj.auth.require-admin-two-factor")).isEqualTo("${OJ_REQUIRE_ADMIN_2FA:true}");
    }

    @Test
    @DisplayName("★ BM-74 · CI không có cửa cho mã trong PR lạ: không pull_request_target, không secrets, không quyền ghi, không chèn tên nhánh hay tiêu đề PR vào shell; action ngoài GitHub và Docker ghim theo commit")
    void ci_khong_co_cua_cho_pr_la() throws IOException {
        List<Path> tep;
        try (Stream<Path> s = Files.list(GOC.resolve(".github/workflows"))) {
            tep = s.toList();
        }
        assertThat(tep).hasSize(4);
        for (Path f : tep) {
            String yml = Files.readString(f);
            assertThat(yml).as(f.getFileName().toString()).doesNotContain("pull_request_target", "workflow_run",
                    "secrets.", "github.event.", "github.head_ref", ": write", "write-all");
            for (Matcher m = Pattern.compile("uses:\\s*(\\S+)").matcher(yml); m.find(); ) {
                assertThat(m.group(1)).matches("(actions|docker)/[^@]+@v\\d+|[^@]+@[0-9a-f]{40}");
            }
        }
    }

    @Test
    @DisplayName("★ BM-75 · .env.example không chứa bí mật thật nào, và .gitignore chặn .env, khoá riêng, tệp chứng thực tunnel")
    void khong_bi_mat_trong_repo() throws IOException {
        List<String> biMat = Files.readAllLines(GOC.resolve(".env.example")).stream()
                .filter(d -> d.matches("[A-Z0-9_]*(SECRET|PASSWORD|TOKEN|KEY)[A-Z0-9_]*=.*")).toList();

        assertThat(biMat).hasSizeGreaterThan(10)
                .allMatch(d -> d.endsWith("=") || d.equals("OJ_MINIO_ACCESS_KEY=ojminio"));
        assertThat(Files.readAllLines(GOC.resolve(".gitignore"))).contains(".env", ".env.local",
                "scripts/.secrets-dev", "infra/cloudflared/*.json", "*.pem", "*.key", "*.p12", "*.pfx");
    }

    @Test
    @DisplayName("★ BM-76 · container máy chấm chỉ xin đúng bốn capability; không privileged, không tắt seccomp mặc định, không mạng hay PID máy chủ, không mở cổng, không gắn thư mục máy chủ, JVM chạy uid 1500")
    void container_may_cham_dung_quyen() throws IOException {
        String chay = lenhDockerRun(TRIEN_KHAI);

        assertThat(chay).contains("--cgroupns=private");
        assertThat(capabilityCua(chay)).containsExactlyInAnyOrder("SYS_ADMIN", "SYS_RESOURCE", "SYS_CHROOT", "NET_ADMIN");
        assertThat(chay).doesNotContain("--privileged", "--security-opt", "seccomp", "apparmor", "docker.sock",
                "--net", "--pid", "--ipc", "--userns", "--uts", "--device", " -v ", "--volume", "--mount", " -p ", "--publish");
        assertThat(Files.readString(TRIEN_KHAI))
                .contains("exec setpriv --reuid=1500 --regid=1500 --init-groups java -jar /app/oj-worker.jar");
    }

    @Test
    @DisplayName("★ BM-76 · bộ test tấn công chạy với đúng quyền của container thật — chạy rộng quyền hơn thì xanh không chứng minh gì")
    void test_tan_cong_cung_quyen_voi_that() throws IOException {
        String that = lenhDockerRun(TRIEN_KHAI);
        String test = lenhDockerRun(KIEM_SANDBOX);

        assertThat(capabilityCua(test)).isEqualTo(capabilityCua(that));
        assertThat(test).contains("--cgroupns=private")
                .doesNotContain("--privileged", "--security-opt", "seccomp", "--net", "--pid", "--ipc");
    }

    @Test
    @DisplayName("★ BM-77 · không script, ảnh hay cấu hình mẫu nào tắt sandbox — tắt là bộ chấm giả lập, bài mang dòng '// EXPECT: AC' được AC")
    void khong_noi_nao_tat_sandbox() throws IOException {
        List<String> co = new ArrayList<>();
        for (String thuMuc : List.of("scripts", "infra", ".github")) {
            try (Stream<Path> s = Files.walk(GOC.resolve(thuMuc))) {
                for (Path f : s.filter(Files::isRegularFile).toList()) {
                    if (Files.readString(f).matches("(?s).*(OJ_SANDBOX_ENABLED|OJ_WORKER_TESTDATA_SOURCE|sandbox\\.enabled).*")) {
                        co.add(f.toString());
                    }
                }
            }
        }

        assertThat(co).isEmpty();
        assertThat(Files.readString(GOC.resolve(".env.example"))).contains("OJ_SANDBOX_ENABLED=true");
        assertThat(Files.readString(GOC.resolve("oj-worker/src/main/resources/application.yml")))
                .contains("enabled: ${OJ_SANDBOX_ENABLED:true}", "testdata-source: ${OJ_WORKER_TESTDATA_SOURCE:api}");
    }

    @Test
    @DisplayName("★ BM-109 · mọi script chép CSDL, bộ test hay .env ra đĩa đều đặt umask 077 — bản sao không để tài khoản khác trên máy đọc được")
    void ban_sao_chi_chu_may_doc_duoc() throws IOException {
        List<String> thieu = new ArrayList<>();
        int ghiBanSao = 0;
        try (Stream<Path> s = Files.list(GOC.resolve("scripts"))) {
            for (Path f : s.filter(p -> p.toString().endsWith(".sh")).toList()) {
                String ma = Files.readString(f);
                if (ma.matches("(?s).*(pg_dump [^\"\\n]*\"?[^\\n]*> \"|pg_basebackup -|mc mirror |cp \"[^\"\\n]*\\.env\").*")) {
                    ghiBanSao++;
                    if (!ma.contains("umask 077")) {
                        thieu.add(f.getFileName().toString());
                    }
                }
            }
        }

        assertThat(ghiBanSao).as("phép dò phải thấy các script sao lưu").isGreaterThanOrEqualTo(4);
        assertThat(thieu).as("khoi-phuc-db.sh được miễn: nó ghi vào thư mục mà sao-luu-db.sh đã tạo với quyền 700")
                .isSubsetOf("khoi-phuc-db.sh");
    }

    private static String lenhDockerRun(Path script) throws IOException {
        Matcher m = Pattern.compile("(?ms)^docker run .*?\" -c \"").matcher(Files.readString(script));
        assertThat(m.find()).as("không thấy lệnh docker run trong %s", script).isTrue();
        return m.group();
    }

    private static List<String> capabilityCua(String lenh) {
        return Pattern.compile("--cap-add[ =](\\S+)").matcher(lenh).results().map(r -> r.group(1)).toList();
    }

    private static String dichCua(String duong) throws IOException {
        return ingress().stream()
                .filter(l -> l.get("path") == null || Pattern.compile(l.get("path").toString()).matcher(duong).find())
                .findFirst().orElseThrow().get("service").toString();
    }

    private static List<Map<String, Object>> ingress() throws IOException {
        List<Map<String, Object>> ra = new ArrayList<>();
        danhSach(docYaml(GOC.resolve("infra/cloudflared/config.yml")).get("ingress")).forEach(l -> ra.add(bang(l)));
        return ra;
    }

    private static Map<String, Map<String, Object>> dichVu() throws IOException {
        Map<String, Map<String, Object>> ra = new java.util.LinkedHashMap<>();
        bang(docYaml(GOC.resolve("docker-compose.yml")).get("services")).forEach((k, v) -> ra.put(k, bang(v)));
        return ra;
    }

    private static Map<String, Object> docYaml(Path tep) throws IOException {
        return bang(new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(tep)));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> bang(Object o) {
        return o == null ? Map.of() : (Map<String, Object>) o;
    }

    private static List<?> danhSach(Object o) {
        return o == null ? List.of() : (List<?>) o;
    }

    private record CauHinh(EnumerablePropertySource<?> nguon) {
        Object getProperty(String khoa) {
            Object v = nguon.getProperty(khoa);
            return v == null ? null : v.toString();
        }

        List<String> getPropertyNames() {
            return Arrays.asList(nguon.getPropertyNames());
        }
    }

    private static CauHinh cauHinhApi() throws IOException {
        return new CauHinh((EnumerablePropertySource<?>) new YamlPropertySourceLoader()
                .load("api", new FileSystemResource(YML_API)).getFirst());
    }
}
