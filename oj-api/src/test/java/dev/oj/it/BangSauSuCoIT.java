package dev.oj.it;

import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.StandingsReader.Dong;
import dev.oj.contests.application.usecase.GetStandingsUseCase;
import dev.oj.contests.application.usecase.RevealStandingsUseCase;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class BangSauSuCoIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired JdbcStandingsReader bang;
    @Autowired StandingsUpdater updater;
    @Autowired GetStandingsUseCase xemBang;
    @Autowired RevealStandingsUseCase congBo;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    @AfterEach
    void huyDiemHen() {
        DiemHenSql.huyHet();
    }

    private Instant truoc(int phut) {
        return bayGio.minus(Duration.ofMinutes(phut));
    }

    private long dangThi() {
        return du.kyThi("ICPC", truoc(120), bayGio.plusSeconds(3600), null, true);
    }

    private int soNguoi(long id) {
        return bang.top(id, 50, false).size();
    }

    private int soLanGhiCongBo(long id) {
        return jdbc.sql("""
                SELECT count(*) FROM audit_log
                 WHERE action = 'CONTEST_STANDINGS_REVEALED' AND entity_id = :id
                """).param("id", id).query(Integer.class).single();
    }

    private void postgresCatKetNoiKhi(String doanSql, Runnable nhip) throws InterruptedException {
        CountDownLatch toiNoi = new CountDownLatch(1);
        CountDownLatch daCat = new CountDownLatch(1);
        Thread luong = new Thread(nhip, "nhip-bi-cat");
        DiemHenSql.hen(luong, doanSql, toiNoi, () -> daCat.getCount() == 0);
        luong.start();
        assertThat(toiNoi.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(jdbc.sql("""
                SELECT pg_terminate_backend(pid) FROM pg_locks
                 WHERE locktype = 'advisory' AND granted
                """).query(Boolean.class).list()).as("đúng một kết nối đang ghi bảng").containsExactly(true);
        daCat.countDown();
        luong.join();
    }

    @Test
    @DisplayName("★ BX-49 · một kỳ thi dồn nhiều lô bài chưa tính → mỗi nhịp chỉ làm một lô, kỳ thi khác lên bảng ngay nhịp đầu")
    void bx49_ky_thi_dong_khong_chan_ky_thi_khac() {
        long dong = dangThi();
        long vang = dangThi();
        du.nhieuNguoi(12).forEach(u -> du.nop(dong, u, PROBLEM_ID, "AC", 100, truoc(60)));
        du.nop(vang, du.nguoi("nguoi-vang"), PROBLEM_ID, "AC", 100, truoc(60));
        StandingsUpdater loNam = du.updater(5, bayGio, new DuLieuBang.BusGhiLai());

        loNam.nhip();
        assertThat(soNguoi(dong)).isEqualTo(5);
        assertThat(soNguoi(vang)).isEqualTo(1);

        loNam.nhip();
        loNam.nhip();
        assertThat(soNguoi(dong)).isEqualTo(12);
    }

    @Test
    @DisplayName("★ BX-50 · Postgres cắt kết nối giữa lúc nhịp đang ghi → bảng không dở dang, kỳ thi sau trong cùng nhịp vẫn lên bảng, nhịp kế tính lại đủ")
    void bx50_dut_ket_noi_giua_nhip() throws InterruptedException {
        long biDut = dangThi();
        long keTiep = dangThi();
        for (long id : new long[]{biDut, keTiep}) {
            du.nop(id, USER_ID, PROBLEM_ID, "WA", 0, truoc(60));
            du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, truoc(50));
        }

        postgresCatKetNoiKhi("INTO contest_problem_standings", updater::nhip);
        assertThat(soNguoi(biDut)).as("dòng tổng đã ghi trước đó cũng phải mất theo").isZero();
        assertThat(soNguoi(keTiep)).isEqualTo(1);

        updater.nhip();
        assertThat(bang.top(biDut, 50, false)).usingRecursiveComparison()
                .isEqualTo(bang.top(keTiep, 50, false));
    }

    @Test
    @DisplayName("★ BX-51 · Postgres cắt kết nối đúng lúc ghi dấu chốt → chưa chốt, chưa công bố, không báo ai; nhịp kế làm lại trọn vẹn đúng một lần")
    void bx51_dut_ket_noi_luc_chot() throws InterruptedException {
        long id = du.kyThi("ICPC", truoc(180), truoc(10), truoc(40), true);
        du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, truoc(60));
        updater.capNhat(du.doc(id));
        du.nhipDongBang(500, bayGio).nhip();
        var bus = new DuLieuBang.BusGhiLai();
        StandingsUpdater nhip = du.updater(500, bayGio, bus);

        postgresCatKetNoiKhi("SET standings_settled_at = ", nhip::nhip);
        assertThat(du.daChot(id)).isFalse();
        assertThat(du.doc(id).daCongBo()).isFalse();
        assertThat(bus.daBao).isEmpty();
        assertThat(soLanGhiCongBo(id)).isZero();

        nhip.nhip();
        assertThat(du.daChot(id)).isTrue();
        assertThat(du.doc(id).daCongBo()).isTrue();
        assertThat(bus.daBao).containsExactly(id);
        assertThat(soLanGhiCongBo(id)).isEqualTo(1);
    }

    @Test
    @DisplayName("★ BX-53 · đồng hồ Postgres nhanh hơn API 20 giây → bài được nhận sát giờ kết thúc bị đóng dấu sau giờ kết thúc, vẫn có điểm và còn nguyên sau khi bảng chốt")
    void bx53_dong_ho_postgres_nhanh_hon() {
        Instant ketThuc = truoc(10);
        long id = du.kyThi("ICPC", truoc(180), ketThuc, null, true);
        long bai = du.nopCho(id, USER_ID, PROBLEM_ID, ketThuc.plusSeconds(20));
        updater.nhip();
        assertThat(du.daChot(id)).as("bài ấy còn chờ chấm").isFalse();

        du.cham(bai, "AC", 100);
        updater.nhip();
        assertThat(soNguoi(id)).isEqualTo(1);
        assertThat(du.daChot(id)).as("lên bảng nhờ nhịp này, không phải nhờ lượt đối chiếu lúc chốt").isFalse();
        updater.nhip();
        assertThat(du.daChot(id)).isTrue();
        assertThat(bang.cuaNguoi(id, USER_ID, false)).map(Dong::soBaiDat).hasValue(1);
    }

    @Test
    @DisplayName("★ BX-54 · sao lưu Postgres đang chạy dở giữa giờ thi → bài vừa chấm xong vẫn lên bảng ngay nhịp kế")
    void bx54_sao_luu_giua_gio_thi() throws Exception {
        long id = dangThi();
        var saoLuu = CompletableFuture.runAsync(() -> trongPostgres("""
                rm -f /tmp/doc-tiep
                pg_dump -U "$POSTGRES_USER" "$POSTGRES_DB" | {
                    until [ -f /tmp/doc-tiep ]; do sleep 0.1; done
                    cat > /dev/null
                }
                """));
        try {
            DiemHenSql.cho(this::dangSaoLuu);
            du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, truoc(1));
            updater.nhip();
            assertThat(soNguoi(id)).isEqualTo(1);
            assertThat(dangSaoLuu()).as("lúc ấy vẫn đang sao lưu").isTrue();
        } finally {
            trongPostgres("touch /tmp/doc-tiep");
            saoLuu.get(30, TimeUnit.SECONDS);
        }
    }

    private boolean dangSaoLuu() {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                                WHERE application_name = 'pg_dump' AND backend_xmin IS NOT NULL)
                """).query(Boolean.class).single();
    }

    private static void trongPostgres(String lenh) {
        try {
            assertThat(POSTGRES.execInContainer("sh", "-c", lenh).getExitCode()).isZero();
        } catch (IOException | InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    @ParameterizedTest(name = "nhịp chụp chạy trước: {0}, tự công bố: {1}")
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    @DisplayName("★ DB-35 · máy chủ tắt từ trước giờ đóng băng tới khi hết ân hạn → bật lại thì bản chụp vẫn đúng lúc đóng băng, bảng vẫn chốt đủ, bất kể nhịp nào chạy trước")
    void db35_may_chu_tat_xuyen_qua_ky_thi(boolean chupTruoc, boolean tuCongBo) {
        long id = du.kyThi("ICPC", truoc(180), truoc(10), truoc(60), tuCongBo);
        long deB = du.de("DE-B");
        du.gan(id, deB, "B", 100);
        du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, truoc(100));
        du.nop(id, USER_ID, deB, "AC", 100, truoc(30));

        Runnable chup = () -> du.nhipDongBang(500, bayGio).nhip();
        if (chupTruoc) {
            chup.run();
        }
        updater.nhip();
        updater.nhip();
        if (!chupTruoc) {
            chup.run();
        }

        assertThat(du.daChot(id)).isTrue();
        assertThat(bang.cuaNguoi(id, USER_ID, false)).map(Dong::soBaiDat).hasValue(2);
        assertThat(bang.cuaNguoi(id, USER_ID, true)).map(Dong::soBaiDat).hasValue(1);
        assertThat(khachThay(id)).isEqualTo(tuCongBo ? 2 : 1);

        AdminHaiLop.lam(() -> congBo.thucHien(id));
        assertThat(khachThay(id)).isEqualTo(2);
        assertThat(soLanGhiCongBo(id)).isEqualTo(1);
    }

    private int khachThay(long id) {
        return xemBang.thucHien(id, null).top().getFirst().soBaiDat();
    }
}
