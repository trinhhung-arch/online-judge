package dev.oj.it;

import dev.oj.contests.application.StandingsEventBus;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.StandingsReader;
import dev.oj.contests.application.port.StandingsReader.Dong;
import dev.oj.contests.application.usecase.GetStandingsUseCase;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import dev.oj.identity.application.usecase.AnonymizeAccountUseCase;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class CacheBangXepHangIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired StandingsReader quaCache;
    @Autowired JdbcStandingsReader postgres;
    @Autowired StandingsEventBus bus;
    @Autowired StandingsUpdater updater;
    @Autowired GetStandingsUseCase getStandings;
    @Autowired AnonymizeAccountUseCase anonymize;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private final Instant batDau = bayGio.minus(Duration.ofHours(3));
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    private long dangThi(Instant dongBang) {
        return du.kyThi("ICPC", batDau, bayGio.plus(Duration.ofHours(1)), dongBang, true);
    }

    private long coBaNguoi() {
        long id = dangThi(null);
        List<Long> cac = du.nhieuNguoi(3);
        for (int i = 0; i < 3; i++) {
            du.nop(id, cac.get(i), PROBLEM_ID, "AC", 100, batDau.plusSeconds(60L * (i + 1)));
        }
        updater.capNhat(du.doc(id));
        return id;
    }

    private static String khoaThat(long id) {
        return "oj:standings:" + id + ":live";
    }

    @Test
    @DisplayName("★ TT-07 · bảng trong cache tự hết hạn sau tối đa 60 giây, nên một sự kiện bị mất không làm bảng cũ sống mãi")
    void tt07_het_han_60_giay() {
        long id = coBaNguoi();
        du.napCache(id);

        assertThat(redis.getExpire(khoaThat(id))).isBetween(1L, 60L);
    }

    @Test
    @DisplayName("★ TT-08 · bảng trống không được ghi vào cache: người ghi điểm đầu tiên hiện ra ngay ở lượt đọc sau")
    void tt08_bang_trong_khong_vao_cache() {
        long id = dangThi(null);
        assertThat(quaCache.top(id, 50, false)).isEmpty();
        assertThat(redis.hasKey(khoaThat(id))).isFalse();

        jdbc.sql("INSERT INTO contest_standings (contest_id, user_id) VALUES (:c, :u)")
                .param("c", id).param("u", USER_ID).update();

        assertThat(quaCache.top(id, 50, false)).hasSize(1);
    }

    @Test
    @DisplayName("★ TT-09 · cache chứa rác hoặc sai kiểu khoá: trả bảng đúng từ Postgres, không ném lỗi ra người xem")
    void tt09_cache_hong() {
        long id = coBaNguoi();
        List<Dong> dung = postgres.top(id, 50, false);

        redis.opsForZSet().add(khoaThat(id), "không phải JSON", 1);
        assertThat(quaCache.top(id, 50, false)).isEqualTo(dung);

        redis.delete(khoaThat(id));
        redis.opsForValue().set(khoaThat(id), "sai kiểu");
        assertThat(quaCache.top(id, 50, false)).isEqualTo(dung);
    }

    @Test
    @DisplayName("★ TT-10 · qua cache rồi quay về không sai một chữ: tên có dấu, emoji, thẻ HTML, dấu nháy; handle và giờ ghi điểm bằng null")
    void tt10_khu_hoi_json() {
        long id = dangThi(null);
        long coDiem = du.nguoi("ten-la");
        long daXoa = du.nguoi("da-xoa");
        jdbc.sql("UPDATE users SET display_name = :ten WHERE id = :u")
                .param("ten", "Nguyễn \"Ất\" <b>đậm</b> \\ 🏆").param("u", coDiem).update();
        try (var admin = GiaLapDanhTinh.dongVai(ADMIN_ID, "admin", Role.ADMIN)) {
            anonymize.thucHien(daXoa);
        }
        du.nop(id, coDiem, PROBLEM_ID, "AC", 100, batDau.plusSeconds(61).plusMillis(123));
        du.nop(id, daXoa, PROBLEM_ID, "WA", 0, batDau.plusSeconds(90));
        updater.capNhat(du.doc(id));

        List<Dong> tuDb = quaCache.top(id, 50, false);
        du.napCache(id);

        assertThat(quaCache.top(id, 50, false)).isEqualTo(tuDb).hasSize(2);
        assertThat(tuDb.get(1).handle()).isNull();
        assertThat(tuDb.get(1).lanGhiDiemCuoi()).isNull();
    }

    @Test
    @DisplayName("★ TT-11 · đọc trúng cache thì không chạm Postgres câu nào; xin ít dòng hơn thì cắt đúng số dòng")
    void tt11_trung_cache_khong_cham_postgres() {
        long id = coBaNguoi();
        List<Dong> dau = quaCache.top(id, 50, false);
        du.napCache(id);

        DemQuery.batDau();
        try {
            assertThat(quaCache.top(id, 50, false)).isEqualTo(dau);
            assertThat(quaCache.top(id, 2, false)).isEqualTo(dau.subList(0, 2));
            assertThat(DemQuery.dem()).isZero();
        } finally {
            DemQuery.dungDem();
        }
    }

    @Test
    @DisplayName("★ TT-21 · Redis mất sạch dữ liệu giữa kỳ thi: bảng dựng lại được hoàn toàn từ Postgres, cache chạy lại ngay ở lượt đọc đầu")
    void tt21_redis_mat_sach() {
        long id = coBaNguoi();
        List<Dong> truoc = quaCache.top(id, 50, false);

        redis.delete(redis.keys("oj:standings:*"));

        assertThat(quaCache.top(id, 50, false)).isEqualTo(truoc).hasSize(3);
        assertThat(redis.hasKey(khoaThat(id))).isTrue();
    }

    @Test
    @DisplayName("★ TT-12 · bảng của kỳ thi này đổi thì chỉ người nghe và cache của kỳ thi này bị đụng")
    void tt12_su_kien_tach_theo_ky_thi() throws Exception {
        long a = coBaNguoi();
        long b = coBaNguoi();
        du.napCache(b);
        AtomicInteger ngheA = new AtomicInteger();
        AtomicInteger ngheB = new AtomicInteger();

        try (var mot = bus.subscribe(a, ngheA::incrementAndGet);
             var hai = bus.subscribe(b, ngheB::incrementAndGet)) {
            bus.bangDaDoi(a);
            DiemHenSql.cho(() -> ngheA.get() == 1);
            assertThat(redis.hasKey(khoaThat(b))).as("cache của B còn nguyên").isTrue();

            bus.bangDaDoi(b);
            DiemHenSql.cho(() -> ngheB.get() == 1);
            assertThat(ngheA).hasValue(1);
            assertThat(mot).isNotSameAs(hai);
        }
    }

    @Test
    @DisplayName("★ TT-13 / TT-14 · bỏ nghe rồi thì không bị gọi nữa; một người nghe ném lỗi không làm người khác mất sự kiện này lẫn sự kiện sau")
    void tt13_tt14_bo_nghe_va_nghe_hong() throws Exception {
        long id = coBaNguoi();
        AtomicInteger daBo = new AtomicInteger();
        AtomicInteger conNghe = new AtomicInteger();
        bus.subscribe(id, daBo::incrementAndGet).close();

        try (var hong = bus.subscribe(id, () -> {
            throw new IllegalStateException("trang này hỏng");
        }); var tot = bus.subscribe(id, conNghe::incrementAndGet)) {
            bus.bangDaDoi(id);
            DiemHenSql.cho(() -> conNghe.get() == 1);
            bus.bangDaDoi(id);
            DiemHenSql.cho(() -> conNghe.get() == 2);
            assertThat(hong).isNotSameAs(tot);
        }
        assertThat(daBo).hasValue(0);
    }

    @Test
    @DisplayName("★ TT-20 · đang đóng băng, ADMIN và người thường thay nhau xem: hai cache không lẫn, người thường không bao giờ nhận bảng thật")
    void tt20_cache_that_va_chup_khong_lan() {
        long id = dangThi(batDau.plusSeconds(3600));
        long a = du.nguoi("nguoi-a");
        du.nop(id, a, PROBLEM_ID, "WA", 0, batDau.plusSeconds(60));
        du.nop(id, a, PROBLEM_ID, "AC", 100, batDau.plusSeconds(4000));
        updater.capNhat(du.doc(id));
        du.nhipDongBang(500, bayGio).nhip();
        CurrentUser admin = new CurrentUser(ADMIN_ID, "admin", Role.ADMIN);

        for (int luot = 0; luot < 3; luot++) {
            assertThat(getStandings.thucHien(id, admin).top()).singleElement()
                    .extracting(Dong::tongDiem).isEqualTo(1);
            assertThat(getStandings.thucHien(id, null).top()).singleElement()
                    .extracting(Dong::tongDiem).isEqualTo(0);
        }
        assertThat(redis.keys("oj:standings:" + id + ":*")).contains(khoaThat(id),
                "oj:standings:" + id + ":frozen");
    }
}
