package dev.oj.it;

import dev.oj.contests.application.StandingsEventBus;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.infrastructure.RedisStandingsEventBus;
import dev.oj.contract.Verdict;
import dev.oj.platform.security.Role;
import dev.oj.platform.web.NgheRedis;
import dev.oj.platform.web.SseStreams;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.HttpStatus;
import org.testcontainers.DockerClientFactory;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class BangTrucTiepHttpIT extends HttpIT {

    private static final String KENH = "oj:standings-changed:";
    private static final Pattern DONG_CUA_TOI = Pattern.compile("\"cuaToi\":\\{[^}]*\"userId\":(\\d+)");
    private static final Pattern DAU_BANG = Pattern.compile("\"top\":\\[\\{[^}]*\"userId\":(\\d+)");

    @Autowired ApplicationContext ctx;
    @Autowired StandingsUpdater updater;
    @Autowired StandingsEventBus bus;

    private final Instant bayGio = Instant.now();
    private DuLieuBang du;
    private long id;

    @BeforeEach
    void dungKyThiDangChay() {
        du = new DuLieuBang(ctx);
        id = du.kyThi("ICPC", bayGio.minus(Duration.ofHours(2)), bayGio.plus(Duration.ofHours(1)), null, true);
    }

    private LuongSse moLuong(String token) throws Exception {
        var luong = new LuongSse(URI.create("http://localhost:" + port + "/api/v1/contests/" + id
                + "/standings/stream"), token);
        luong.awaitLineContaining("\"contestId\":" + id);
        return luong;
    }

    private void batDauLuc(Instant luc) {
        jdbc.sql("UPDATE contests SET starts_at = :luc WHERE id = :id")
                .param("luc", DuLieuBang.gio(luc)).param("id", id).update();
    }

    private void dat(long userId, long problemId, Instant luc) {
        du.nop(id, userId, problemId, "AC", 100, luc);
        updater.capNhat(du.doc(id));
    }

    private void dongBangTu(Instant luc) {
        jdbc.sql("UPDATE contests SET freeze_at = :luc WHERE id = :id")
                .param("luc", DuLieuBang.gio(luc)).param("id", id).update();
        du.nhipDongBang(500, Instant.now()).nhip();
    }

    private void khiRedisTreo(Runnable viec) {
        var docker = DockerClientFactory.instance().client();
        docker.pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            viec.run();
        } finally {
            docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
        DiemHenSql.cho(this::redisTraLoi);
    }

    private boolean redisTraLoi() {
        try {
            redis.hasKey(KENH);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static long doc(Pattern mau, String dong) {
        var khop = mau.matcher(dong);
        assertThat(khop.find()).as(dong).isTrue();
        return Long.parseLong(khop.group(1));
    }

    private static String redisCli(String... lenh) {
        List<String> cac = new ArrayList<>(List.of("redis-cli"));
        cac.addAll(List.of(lenh));
        try {
            return REDIS.execInContainer(cac.toArray(String[]::new)).getStdout();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("★ TT-27 · đường nghe Redis bị cắt giữa giờ thi → máy chủ tự nghe lại, lần đổi bảng sau vẫn tới người đang xem")
    void tt27_dut_duong_nghe() throws Exception {
        try (var nguoiXem = moLuong(bearerDev())) {
            assertThat(redisCli("CLIENT", "KILL", "TYPE", "pubsub").strip()).isNotEqualTo("0");
            DiemHenSql.cho(() -> redisCli("PUBSUB", "CHANNELS", KENH + id).contains(KENH + id));

            dat(USER_ID, PROBLEM_ID, bayGio.minusSeconds(600));

            nguoiXem.awaitLineContaining("\"soBaiDat\":1");
        }
    }

    @Test
    @DisplayName("★ TT-28 · Redis treo khi đang có người xem trực tiếp → luồng không đứt; Redis chạy lại thì lần đổi bảng kế tiếp mang đủ cả thay đổi lúc nó treo")
    void tt28_redis_treo_khi_dang_xem() throws Exception {
        long a = du.nguoi("nguoi-a");
        long b = du.nguoi("nguoi-b");
        try (var nguoiXem = moLuong(bearerDev())) {
            khiRedisTreo(() -> dat(a, PROBLEM_ID, bayGio.minusSeconds(600)));
            dat(b, PROBLEM_ID, bayGio.minusSeconds(500));

            assertThat(nguoiXem.awaitLineContaining("\"handle\":\"nguoi-b\""))
                    .contains("\"handle\":\"nguoi-a\"");
        }
    }

    @Test
    @DisplayName("★ TT-30 · người xem cuối cùng rời đi đúng lúc Redis treo → Redis chạy lại thì người sau vẫn đăng ký được và nhận tin bảng đổi")
    void tt30_nguoi_cuoi_roi_di_luc_redis_treo() throws Exception {
        var nghe = new RedisMessageListenerContainer();
        nghe.setConnectionFactory(redis.getRequiredConnectionFactory());
        nghe.afterPropertiesSet();
        nghe.start();
        try {
            var kenhRieng = new RedisStandingsEventBus(redis, new NgheRedis(nghe));
            AutoCloseable nguoiCuoi = kenhRieng.subscribe(id, () -> { });
            khiRedisTreo(() -> SseStreams.dongIm(nguoiCuoi));

            var nhanTin = new CountDownLatch(1);
            assertThat(CompletableFuture.supplyAsync(() -> kenhRieng.subscribe(id, nhanTin::countDown)))
                    .succeedsWithin(Duration.ofSeconds(10));
            kenhRieng.bangDaDoi(id);
            assertThat(nhanTin.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            nghe.destroy();
        }
    }

    @Test
    @DisplayName("★ TT-29 · 30 thí sinh cùng xem trực tiếp, bảng đổi một lần → ai cũng nhận, và mỗi người nhận đúng dòng của chính mình")
    void tt29_nhieu_nguoi_cung_xem() throws Exception {
        List<Long> nguoi = du.nhieuNguoi(30);
        nguoi.forEach(u -> du.nop(id, u, PROBLEM_ID, "WA", 0, bayGio.minusSeconds(900)));
        updater.capNhat(du.doc(id));
        List<LuongSse> cac = new ArrayList<>();
        try {
            for (long u : nguoi) {
                cac.add(moLuong(bearer(u, "thi-sinh", Role.USER)));
            }
            long vuaDat = nguoi.getLast();

            dat(vuaDat, PROBLEM_ID, bayGio.minusSeconds(600));

            for (int i = 0; i < cac.size(); i++) {
                String bangMoi = cac.get(i).awaitSoDong("\"contestId\":" + id, 2);
                assertThat(doc(DAU_BANG, bangMoi)).isEqualTo(vuaDat);
                assertThat(doc(DONG_CUA_TOI, bangMoi)).isEqualTo(nguoi.get(i));
            }
        } finally {
            cac.forEach(LuongSse::close);
        }
    }

    @Test
    @DisplayName("★ DB-34 · đang xem trực tiếp thì tới giờ đóng băng → từ đó chỉ nhận bản chụp, dù có người vừa đạt thêm bài; ADMIN vẫn nhận bảng thật")
    void db34_luong_mo_xuyen_qua_gio_dong_bang() throws Exception {
        long deB = du.de("DE-B");
        du.gan(id, deB, "B", 100);
        long a = du.nguoi("nguoi-a");
        try (var nguoiXem = moLuong(bearerDev());
             var admin = moLuong(bearer(ADMIN_ID, "admin", Role.ADMIN))) {
            dat(a, PROBLEM_ID, bayGio.minusSeconds(600));
            nguoiXem.awaitLineContaining("\"soBaiDat\":1");

            dongBangTu(Instant.now());
            nguoiXem.awaitLineContaining("\"dongBang\":true");
            dat(a, deB, Instant.now());

            admin.awaitLineContaining("\"soBaiDat\":2");
            assertThat(nguoiXem.awaitLineContaining("\"soBaiChoSauFreeze\":1")).contains("\"soBaiDat\":1");
            assertThat(nguoiXem.everything()).doesNotContain("\"soBaiDat\":2");
        }
    }

    @Test
    @DisplayName("★ BX-52 · trọn một kỳ thi nhìn từ bảng: đăng ký, nộp, chấm, lên bảng, đóng băng, nộp tiếp, hết giờ, tự công bố — một luồng mở suốt nhận đúng từng chặng")
    void bx52_tron_mot_ky_thi() throws Exception {
        String nguoiB = bearer(du.nguoi("nguoi-b"), "nguoi-b", Role.USER);
        String ketQuaCuaB = "\"displayName\":\"nguoi-b\",\"tongDiem\":1";
        batDauLuc(bayGio.plus(Duration.ofMinutes(10)));
        for (String token : List.of(bearerDev(), nguoiB)) {
            assertThat(goi(http.post().uri("/api/v1/contests/{id}/register", id)
                    .header("Authorization", token)).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        }
        batDauLuc(bayGio.minus(Duration.ofMinutes(30)));

        try (var nguoiXem = moLuong(bearerDev())) {
            nopQuaApi(bearerDev());
            nguoiXem.awaitLineContaining("\"soBaiDat\":1");
            assertThat(bangKhachThay()).containsExactly("1 dev 1");

            // Giờ nộp lấy theo đồng hồ Postgres, có thể lệch với máy chạy test: chừa ra vài phút.
            jdbc.sql("UPDATE submissions SET created_at = created_at - interval '5 minutes'").update();
            dongBangTu(bayGio.minus(Duration.ofMinutes(2)));
            nopQuaApi(nguoiB);
            nguoiXem.awaitLineContaining("\"soBaiChoSauFreeze\":1");
            assertThat(bangKhachThay()).containsExactly("1 dev 1", "2 nguoi-b 0");
            assertThat(nguoiXem.everything()).doesNotContain(ketQuaCuaB);

            du.updater(500, bayGio.plus(Duration.ofHours(2)), bus).nhip();
            assertThat(du.daChot(id)).isTrue();
            assertThat(nguoiXem.awaitLineContaining(ketQuaCuaB)).contains("\"dongBang\":false");
            assertThat(bangKhachThay()).containsExactly("1 dev 1", "2 nguoi-b 1");
        }
    }

    private void nopQuaApi(String token) {
        assertThat(goi(http.post().uri("/api/v1/submissions").header("Authorization", token)
                .body(Map.of("problemId", PROBLEM_ID, "languageCode", "cpp20", "source", "int main(){}")))
                .getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        du.chamHet(Verdict.AC);
        updater.nhip();
    }

    @SuppressWarnings("unchecked")
    private List<String> bangKhachThay() {
        var top = (List<Map<String, Object>>) goi(http.get().uri("/api/v1/contests/{id}/standings", id))
                .getBody().get("top");
        return top.stream().map(d -> d.get("hang") + " " + d.get("handle") + " " + d.get("soBaiDat")).toList();
    }
}
