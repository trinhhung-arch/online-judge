package dev.oj.it;

import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.usecase.RevealStandingsUseCase;
import dev.oj.contests.domain.Contest;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;

class CongBoTuDongIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired ContestRepository contests;
    @Autowired StandingsUpdater updater;
    @Autowired RevealStandingsUseCase reveal;

    private final Instant bayGio = Instant.now();

    @AfterEach
    void huyDiemHen() {
        DiemHenSql.huyHet();
    }

    private long kyThiDaXong(boolean tuCongBo) {
        return contests.tao(new ContestRepository.ContestMoi("cong-bo-" + System.nanoTime(),
                "Thi thử", "ICPC", bayGio.minus(Duration.ofHours(3)),
                bayGio.minus(Duration.ofMinutes(10)), bayGio.minus(Duration.ofHours(1)), 20, true,
                tuCongBo, ADMIN_ID));
    }

    private void nhipNhuBoLapLich() {
        try (var khach = GiaLapDanhTinh.khach()) {
            updater.nhip();
            assertThat(khach).isNotNull();
        }
    }

    private void henMotNhipChenTruocCauCongBo() {
        DiemHenSql.hen(Thread.currentThread(), "SET unfrozen_at", new CountDownLatch(1), () -> {
            CompletableFuture.runAsync(updater::nhip).join();
            return true;
        });
    }

    private List<Long> nguoiCongBo(long contestId) {
        return jdbc.sql("""
                SELECT actor_id FROM audit_log
                 WHERE action = 'CONTEST_STANDINGS_REVEALED' AND entity_id = :c
                """).param("c", contestId).query(Long.class).list();
    }

    private void chiHeThongCongBoMotLan(long contestId) {
        DiemHenSql.cho(() -> !nguoiCongBo(contestId).isEmpty());
        assertThat(nguoiCongBo(contestId)).as("actor_id của từng dòng audit công bố")
                .containsExactly((Long) null);
    }

    @Test
    @DisplayName("★ DB-13 · revealAfterEnd bật: bảng chốt là tự công bố — hết đóng băng, audit ghi người làm là hệ thống")
    void tu_cong_bo_khi_chot_bang() {
        long id = kyThiDaXong(true);

        nhipNhuBoLapLich();

        Contest contest = contests.timTheoId(id).orElseThrow();
        assertThat(contest.daCongBo()).isTrue();
        assertThat(contest.dangDongBang(Instant.now())).isFalse();
        assertThat(contests.canCapNhat(Instant.now())).extracting(Contest::id).doesNotContain(id);
        chiHeThongCongBoMotLan(id);
    }

    @Test
    @DisplayName("★ DB-15 · hai nhịp cùng công bố chen nhau → đúng MỘT dòng audit")
    void hai_nhip_cung_cong_bo() throws InterruptedException {
        long id = kyThiDaXong(true);
        var du = new DuLieuBang(ctx);
        Thread nhipHai = new Thread(updater::nhip, "nhip-hai");
        DiemHenSql.hen(Thread.currentThread(), "SET unfrozen_at", new CountDownLatch(1), () -> {
            if (nhipHai.getState() == Thread.State.NEW) {
                nhipHai.start();
            }
            return du.coLuotChoKhoa();
        });

        nhipNhuBoLapLich();
        nhipHai.join();

        chiHeThongCongBoMotLan(id);
        assertThat(jdbc.sql("SELECT count(*) FROM standings_drift_checks WHERE contest_id = :c")
                .param("c", id).query(Long.class).single()).as("số lượt chốt").isEqualTo(1);
    }

    @Test
    @DisplayName("★ DB-15 · ADMIN bấm công bố đúng lúc nhịp nền công bố → đúng MỘT dòng audit")
    void admin_cong_bo_dung_luc_nhip_nen() {
        long id = kyThiDaXong(true);
        henMotNhipChenTruocCauCongBo();

        try (var phien = GiaLapDanhTinh.dongVai(ADMIN_ID, "admin", Role.ADMIN)) {
            reveal.thucHien(id);
            assertThat(phien).isNotNull();
        }

        chiHeThongCongBoMotLan(id);
    }

    @Test
    @DisplayName("DB-13 · revealAfterEnd tắt: bảng vẫn chốt nhưng còn đóng băng, chờ ADMIN công bố")
    void tat_tu_cong_bo_thi_cho_admin() {
        long id = kyThiDaXong(false);

        nhipNhuBoLapLich();

        Contest contest = contests.timTheoId(id).orElseThrow();
        assertThat(contest.daCongBo()).isFalse();
        assertThat(contest.dangDongBang(Instant.now())).isTrue();
        assertThat(contests.canCapNhat(Instant.now())).extracting(Contest::id).doesNotContain(id);
    }
}
