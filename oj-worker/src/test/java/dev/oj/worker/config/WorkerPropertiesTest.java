package dev.oj.worker.config;

import dev.oj.worker.WorkerFixtures;
import dev.oj.worker.config.WorkerProperties.Sandbox;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkerPropertiesTest {

    @Test
    @DisplayName("★ SB-18 · cache đặt dưới thư mục isolate gắn vào box, dưới PCH hay dưới gốc box → từ chối khởi động")
    void cache_trong_tam_nhin_cua_box_thi_tu_choi() {
        for (String dir : new String[]{"/usr/local/oj-cache", "/lib/oj", "/bin/x", "/dev/shm/oj",
                "/opt/oj/pch/cache", "/var/local/lib/isolate/cache"}) {
            assertThatThrownBy(() -> sandbox(true, dir))
                    .as(dir)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("cache.dir");
        }
    }

    @Test
    @DisplayName("SB-18 · cache ở chỗ an toàn, tên chỉ trùng tiền tố, hoặc sandbox tắt → khởi động bình thường")
    void cache_ngoai_box_thi_cho_qua() {
        for (String dir : new String[]{"/var/tmp/oj-worker", "/usrlocal/oj", "/srv/oj-cache"}) {
            assertThatCode(() -> sandbox(true, dir)).as(dir).doesNotThrowAnyException();
        }
        assertThatCode(() -> sandbox(false, "/usr/local/oj-cache"))
                .as("không có isolate thì không có box nào để lộ")
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ ADR 026 · progress-interval không ngắn hơn lease → từ chối khởi động")
    void progress_interval_phai_ngan_hon_lease() {
        WorkerProperties goc = WorkerFixtures.properties(Path.of("/var/tmp/oj-worker"));

        for (java.time.Duration khoang : new java.time.Duration[]{
                goc.lease(), goc.lease().plusSeconds(1), java.time.Duration.ZERO, null}) {
            assertThatThrownBy(() -> new WorkerProperties(goc.hostName(), goc.arch(), goc.slots(),
                    goc.lease(), khoang, goc.idlePoll(), goc.shutdownGrace(),
                    goc.requestTimeout(), goc.resultRetryMin(), goc.resultRetryMax(),
                    goc.apiBaseUrl(), goc.internalSecret(), goc.hostFactor(), goc.sandbox()))
                    .as(String.valueOf(khoang))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("progress-interval");
        }
    }

    @Test
    @DisplayName("★ BM-88 · thiếu shared secret, hoặc ngắn hơn 32 ký tự → worker từ chối khởi động, và câu lỗi không chép lại giá trị ấy vào log")
    void secret_ngan_thi_tu_choi() {
        for (String secret : new String[]{null, "", "moc-secret-ngan", "z".repeat(31)}) {
            assertThatThrownBy(() -> voiSecret(secret)).as(String.valueOf(secret))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("OJ_INTERNAL_SHARED_SECRET")
                    .hasMessageNotContainingAny("moc-secret-ngan", "zzz");
        }
        assertThatCode(() -> voiSecret("z".repeat(32))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ CL-14 · kiểu máy không phải arm64 hay amd64 → từ chối khởi động, thay vì lên rồi không nhận bài nào")
    void kieu_may_la_thi_tu_choi() {
        for (String arch : new String[]{"x86_64", "aarch64", "ARM64", " ", "", null}) {
            assertThatThrownBy(() -> voiKieuMay(arch)).as(String.valueOf(arch))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("OJ_WORKER_ARCH");
        }
        for (String arch : new String[]{"arm64", "amd64"}) {
            assertThatCode(() -> voiKieuMay(arch)).as(arch).doesNotThrowAnyException();
        }
    }

    private static WorkerProperties voiKieuMay(String arch) {
        WorkerProperties g = WorkerFixtures.properties(Path.of("/var/tmp/oj-worker"));
        return new WorkerProperties(g.hostName(), arch, g.slots(), g.lease(), g.progressInterval(), g.idlePoll(),
                g.shutdownGrace(), g.requestTimeout(), g.resultRetryMin(), g.resultRetryMax(),
                g.apiBaseUrl(), g.internalSecret(), g.hostFactor(), g.sandbox());
    }

    private static WorkerProperties voiSecret(String secret) {
        WorkerProperties g = WorkerFixtures.properties(Path.of("/var/tmp/oj-worker"));
        return new WorkerProperties(g.hostName(), g.arch(), g.slots(), g.lease(), g.progressInterval(), g.idlePoll(),
                g.shutdownGrace(), g.requestTimeout(), g.resultRetryMin(), g.resultRetryMax(),
                g.apiBaseUrl(), secret, g.hostFactor(), g.sandbox());
    }

    private static Sandbox sandbox(boolean enabled, String cacheDir) {
        Sandbox s = WorkerFixtures.sandbox(Path.of("/var/tmp/oj-worker"));
        return new Sandbox(enabled, s.isolateBinary(), s.boxRoot(), s.firstBoxId(),
                s.watchdogSlack(), s.programPath(), s.compile(), s.run(),
                new Sandbox.Cache(Path.of(cacheDir), s.cache().maxSize()), s.benchmark());
    }
}
