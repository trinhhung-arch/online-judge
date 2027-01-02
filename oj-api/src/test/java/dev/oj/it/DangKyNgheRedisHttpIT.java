package dev.oj.it;

import dev.oj.contests.application.StandingsEventBus;
import dev.oj.contests.infrastructure.RedisStandingsEventBus;
import dev.oj.platform.security.Role;
import dev.oj.platform.web.NgheRedis;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.redis.autoconfigure.RedisMessageListenerContainerConfigurer;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class DangKyNgheRedisHttpIT extends HttpIT {

    private static final String BANG = "/api/v1/contests/{ky-thi}/standings/stream";
    private static final String BAI_NOP = "/api/v1/submissions/{bai}/stream";
    private static final Duration VAI_GIAY = Duration.ofSeconds(8);

    @Autowired ApplicationContext ctx;
    @Autowired StandingsEventBus bus;
    @Autowired RedisMessageListenerContainer nghe;
    @Autowired RedisMessageListenerContainerConfigurer cauHinhUngDung;

    private final HttpClient may = HttpClient.newBuilder().executor(Executors.newVirtualThreadPerTaskExecutor()).build();
    private DuLieuBang du;
    private long kyThi;
    private long bai;

    @BeforeEach
    void dungKyThiDangChay() {
        du = new DuLieuBang(ctx);
        Instant bayGio = Instant.now();
        kyThi = du.kyThi("ICPC", bayGio.minusSeconds(7200), bayGio.plusSeconds(3600), null, true);
        bai = du.nopCho(kyThi, USER_ID, PROBLEM_ID, bayGio.minusSeconds(600));
        moiNguoiRoiDi();
    }

    // Luồng còn mở thì lúc tắt, máy chủ đợi đủ 30 giây và surefire phải tắt ép cả lượt test.
    @AfterEach
    void dongMoiLuong() {
        may.shutdownNow();
    }

    private void moiNguoiRoiDi() {
        List.copyOf(nguoiNghe().keySet()).forEach(nghe::removeMessageListener);
        assertThat(nguoiNghe()).as("chưa ai xem gì").isEmpty();
    }

    @SuppressWarnings("unchecked")
    private Map<MessageListener, ?> nguoiNghe() {
        return (Map<MessageListener, ?>) ReflectionTestUtils.getField(nghe, "listenerTopics");
    }

    private URI uri(String duong) {
        return URI.create("http://localhost:" + port
                + duong.replace("{ky-thi}", "" + kyThi).replace("{bai}", "" + bai));
    }

    /** Chỉ xong khi máy chủ đã ĐÓNG luồng: đó là lúc trang chuyển sang hỏi định kỳ. */
    private CompletableFuture<String> moRoiChoDong(String duong, String token) {
        return may.sendAsync(HttpRequest.newBuilder(uri(duong)).header("Authorization", token).build(),
                HttpResponse.BodyHandlers.ofString()).thenApply(r -> r.statusCode() + " " + r.body());
    }

    private static void redis(boolean treo) {
        var docker = DockerClientFactory.instance().client();
        if (treo) {
            docker.pauseContainerCmd(REDIS.getContainerId()).exec();
        } else {
            docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
    }

    private RedisMessageListenerContainer ngheRieng(RedisConnectionFactory ketNoi) {
        var rieng = new RedisMessageListenerContainer();
        cauHinhUngDung.configure(rieng, ketNoi);
        rieng.afterPropertiesSet();
        return rieng;
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {BANG, BAI_NOP})
    @DisplayName("★ TT-25 · Redis treo khi chưa ai xem trực tiếp → luồng đóng lại trong vài giây, không báo lỗi, để trang lùi về hỏi định kỳ")
    void tt25_redis_treo(String duong) {
        redis(true);
        try {
            assertThat(moRoiChoDong(duong, bearerDev())).succeedsWithin(VAI_GIAY).asString().startsWith("200 ")
                    .as("có bảng rồi mới đóng thì trang tưởng đang trực tiếp, mở lại mỗi 2 giây").doesNotContain("contestId")
                    .contains(duong.equals(BAI_NOP) ? "\"status\":\"QUEUED\"" : "");
        } finally {
            redis(false);
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {BANG, BAI_NOP})
    @DisplayName("★ TT-26 · mở luồng hỏng vì Redis treo → không để lại người nghe nào trong máy chủ, người đang xem không bị động tới")
    void tt26_mo_hong_thi_khong_de_lai_nguoi_nghe(String duong) throws Exception {
        try (var dangXem = new LuongSse(uri(BANG), bearerDev())) {
            dangXem.awaitLineContaining("\"contestId\":" + kyThi);
            var truoc = List.copyOf(nguoiNghe().keySet());
            redis(true);
            try {
                for (int i = 0; i < 3; i++) {
                    assertThat(moRoiChoDong(duong, bearerDev())).succeedsWithin(VAI_GIAY);
                }
            } finally {
                redis(false);
            }
            assertThat(nguoiNghe().keySet()).containsExactlyInAnyOrderElementsOf(truoc);
        }
    }

    @ParameterizedTest(name = "đã có người xem từ trước: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("★ TT-33 · Redis treo, 80 người cùng mở bảng → ai cũng được trả lời trong vài giây, không xếp hàng chờ nhau")
    void tt33_dong_nguoi_mo_luc_redis_treo(boolean daCoNguoiXem) throws Exception {
        List<Long> nguoi = du.nhieuNguoi(80);
        AutoCloseable dangXem = daCoNguoiXem ? bus.subscribe(kyThi, () -> { }) : () -> { };
        redis(true);
        try {
            CompletableFuture<?>[] cac = nguoi.stream()
                    .map(u -> moRoiChoDong(BANG, bearer(u, "thi-sinh", Role.USER))).toArray(CompletableFuture[]::new);
            assertThat(CompletableFuture.allOf(cac)).succeedsWithin(VAI_GIAY);
        } finally {
            redis(false);
            dangXem.close();
        }
    }

    @Test
    @DisplayName("★ TT-31 · 40 người cùng mở bảng một lúc khi chưa ai xem, rồi bảng đổi đúng một lần → mỗi người nhận đúng một tin")
    void tt31_cung_mo_mot_luc() throws Exception {
        List<Long> nguoi = du.nhieuNguoi(40);
        for (int lan = 1; lan <= 5; lan++) {
            moiNguoiRoiDi();
            List<Queue<String>> bangNhanDuoc = nguoi.stream().map(this::xemBang).toList();
            DiemHenSql.cho(() -> bangNhanDuoc.stream().allMatch(b -> b.size() >= 1));
            bus.bangDaDoi(kyThi);
            DiemHenSql.cho(() -> bangNhanDuoc.stream().allMatch(b -> b.size() >= 2));
            Thread.sleep(500);
            assertThat(bangNhanDuoc.stream().map(Queue::size))
                    .as("lượt %d: mỗi người một bảng lúc mở, một bảng lúc đổi", lan).containsOnly(2);
        }
    }

    private Queue<String> xemBang(long userId) {
        Queue<String> cac = new ConcurrentLinkedQueue<>();
        may.sendAsync(HttpRequest.newBuilder(uri(BANG)).header("Authorization", bearer(userId, "thi-sinh", Role.USER)).build(),
                        HttpResponse.BodyHandlers.ofLines())
                .thenAccept(r -> r.body().filter(d -> d.contains("\"contestId\":")).forEach(cac::add));
        return cac;
    }

    @Test
    @DisplayName("★ TT-34 · người xem cuối cùng rời đi đúng lúc người mới vào → người mới vẫn nhận tin bảng đổi, lần nào cũng vậy")
    void tt34_nguoi_cuoi_roi_di_dung_luc_nguoi_moi_vao() throws Exception {
        try (var tay = Executors.newFixedThreadPool(2)) {
            for (int lan = 0; lan < 400; lan++) {
                AutoCloseable nguoiCuoi = bus.subscribe(kyThi, () -> { });
                var nhanTin = new CountDownLatch(1);
                var cungLuc = new CyclicBarrier(2);
                int lech = lan % 20;
                var roiDi = tay.submit(() -> {
                    cungLuc.await();
                    quayVong(lech);
                    nguoiCuoi.close();
                    return null;
                });
                var moiVao = tay.submit(() -> {
                    cungLuc.await();
                    quayVong(19 - lech);
                    return bus.subscribe(kyThi, nhanTin::countDown);
                });
                roiDi.get(5, TimeUnit.SECONDS);
                try (AutoCloseable nguoiMoi = moiVao.get(5, TimeUnit.SECONDS)) {
                    bus.bangDaDoi(kyThi);
                    assertThat(nhanTin.await(3, TimeUnit.SECONDS)).as("lượt %d", lan).isTrue();
                }
            }
        }
    }

    private static void quayVong(int buoc) {
        long han = System.nanoTime() + buoc * 20_000L;
        while (System.nanoTime() < han) {
            Thread.onSpinWait();
        }
    }

    @Test
    @DisplayName("★ TT-25, TT-32 · Redis tắt hẳn khi API đang chạy và chưa ai xem → người mở bảng được trả lời trong vài giây; tắt API lúc ấy cũng xong trong vài giây")
    void tt25_tt32_redis_tat_han() throws Exception {
        try (var redisRieng = new GenericContainer<>(REDIS.getDockerImageName()).withExposedPorts(6379)) {
            redisRieng.start();
            var ketNoi = new LettuceConnectionFactory(
                    new RedisStandaloneConfiguration(redisRieng.getHost(), redisRieng.getFirstMappedPort()),
                    ((LettuceConnectionFactory) redis.getRequiredConnectionFactory()).getClientConfiguration());
            ketNoi.afterPropertiesSet();
            ketNoi.start();
            ketNoi.getConnection().ping();
            var rieng = ngheRieng(ketNoi);
            rieng.start();
            redisRieng.stop();

            var kenh = new RedisStandingsEventBus(redis, new NgheRedis(rieng));
            assertThat(CompletableFuture.supplyAsync(() -> "nghe: " + kenh.subscribe(kyThi, () -> { })))
                    .succeedsWithin(VAI_GIAY).isEqualTo("nghe: null");

            var vanConNguoiMo = CompletableFuture.runAsync(() -> {
                for (int i = 0; i < 20; i++) {
                    kenh.subscribe(kyThi, () -> { });
                }
            });
            Thread.sleep(300);
            assertThat(CompletableFuture.runAsync(rieng::stop)).as("tắt API").succeedsWithin(Duration.ofSeconds(12));
            assertThat(vanConNguoiMo).succeedsWithin(VAI_GIAY);
        }
    }

    @Test
    @DisplayName("★ TT-35 · API khởi động lúc Redis treo và đã có người chờ xem → vẫn khởi động được; Redis chạy lại thì người sau nghe được")
    void tt35_khoi_dong_luc_redis_treo() throws Exception {
        var rieng = ngheRieng(redis.getRequiredConnectionFactory());
        var kenh = new RedisStandingsEventBus(redis, new NgheRedis(rieng));
        redis(true);
        try {
            assertThat(kenh.subscribe(kyThi, () -> { })).as("chưa khởi động xong thì chưa nhận người nghe").isNull();
            assertThatCode(rieng::start).doesNotThrowAnyException();
            assertThat(kenh.subscribe(kyThi, () -> { })).as("Redis vẫn treo").isNull();
        } finally {
            redis(false);
        }
        var nhanTin = new CountDownLatch(1);
        try (AutoCloseable nguoiSau = kenh.subscribe(kyThi, nhanTin::countDown)) {
            assertThat(nguoiSau).isNotNull();
            kenh.bangDaDoi(kyThi);
            assertThat(nhanTin.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            rieng.destroy();
        }
    }
}
