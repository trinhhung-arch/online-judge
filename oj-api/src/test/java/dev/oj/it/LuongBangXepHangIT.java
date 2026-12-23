package dev.oj.it;

import dev.oj.contests.api.StandingsSseController;
import dev.oj.contests.application.StandingsEventBus;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.usecase.GetStandingsUseCase;
import dev.oj.contests.domain.ContestsException;
import dev.oj.platform.web.SseStreams;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class LuongBangXepHangIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired StandingsUpdater updater;
    @Autowired GetStandingsUseCase getStandings;
    @Autowired StandingsEventBus bus;
    @Autowired SseStreams streams;

    private final Instant bayGio = Instant.now();
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    @AfterEach
    void boHen() {
        DiemHenSql.huyHet();
    }

    private long dangThi() {
        return du.kyThi("ICPC", bayGio.minusSeconds(7200), bayGio.plusSeconds(3600), null, true);
    }

    private void bangDoi(long id) {
        du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, bayGio.minusSeconds(3600));
        updater.capNhat(du.doc(id));
    }

    private static String daNhan(MockHttpServletResponse luong) {
        return new String(luong.getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("★ TT-19 · bảng đổi đúng lúc trang vừa mở luồng và chưa kịp nghe → thay đổi ấy vẫn phải tới trang")
    void tt19_khe_ho_luc_mo_luong() throws Exception {
        long id = dangThi();
        MockHttpServletResponse luong = trang((contestId, khiDoi) -> {
            bangDoi(id);
            return bus.subscribe(contestId, khiDoi);
        }).perform(get("/api/v1/contests/{id}/standings/stream", id)).andReturn().getResponse();

        DiemHenSql.cho(() -> daNhan(luong).contains("\"soBaiDat\":1"));
    }

    @Test
    @DisplayName("★ TT-24 · bảng đổi giữa lúc bảng đầu tiên đang được đọc → bảng cũ không bao giờ tới trang sau bảng mới")
    void tt24_bang_cu_khong_de_bang_moi() throws Exception {
        long id = dangThi();
        AtomicReference<Thread> suKien = new AtomicReference<>();
        MockHttpServletResponse luong = trang((contestId, khiDoi) -> {
            suKien.set(new Thread(khiDoi));
            DiemHenSql.hen(Thread.currentThread(), "rank() OVER", new CountDownLatch(1), () -> {
                Thread t = suKien.get();
                if (t.getState() == Thread.State.NEW) {
                    bangDoi(id);
                    t.start();
                }
                return t.getState() == Thread.State.WAITING || !t.isAlive();
            });
            return () -> { };
        }).perform(get("/api/v1/contests/{id}/standings/stream", id)).andReturn().getResponse();
        suKien.get().join(DiemHenSql.TRAN_CHO.toMillis());

        assertThat(daNhan(luong).split("event:")).as("bảng cũ rồi tới bảng mới, không ngược lại")
                .hasSize(3)
                .satisfies(cac -> assertThat(cac[1]).contains("\"top\":[]"))
                .satisfies(cac -> assertThat(cac[2]).doesNotContain("\"top\":[]"));
    }

    @Test
    @DisplayName("★ TT-23 · mở luồng mà không đọc được bảng (kỳ thi không có thật) → báo lỗi, không để lại người nghe nào trên Redis")
    void tt23_mo_hong_thi_thoi_nghe() {
        AtomicInteger dangNghe = new AtomicInteger();
        MockMvc trang = trang((contestId, khiDoi) -> {
            dangNghe.incrementAndGet();
            return dangNghe::decrementAndGet;
        });

        assertThatThrownBy(() -> trang.perform(
                get("/api/v1/contests/{id}/standings/stream", 987_654_321L)))
                .hasRootCauseInstanceOf(ContestsException.class);
        assertThat(dangNghe).hasValue(0);
    }

    private MockMvc trang(Nghe nghe) {
        StandingsEventBus busThu = new StandingsEventBus() {
            @Override
            public void bangDaDoi(long contestId) {
                bus.bangDaDoi(contestId);
            }

            @Override
            public AutoCloseable subscribe(long contestId, Runnable khiDoi) {
                return nghe.dangKy(contestId, khiDoi);
            }
        };
        return MockMvcBuilders.standaloneSetup(
                new StandingsSseController(getStandings, busThu, streams)).build();
    }

    private interface Nghe {
        AutoCloseable dangKy(long contestId, Runnable khiDoi);
    }
}
