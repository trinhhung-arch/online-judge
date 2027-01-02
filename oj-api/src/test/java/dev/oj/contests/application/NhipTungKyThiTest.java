package dev.oj.contests.application;

import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.port.StandingsLock;
import dev.oj.contests.application.port.StandingsRepository;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.ContestFormat.KetQuaDe;
import dev.oj.contests.domain.ContestFormat.TongKet;
import dev.oj.contests.domain.ContestFormats;
import dev.oj.judging.application.published.JudgingQueries;
import dev.oj.platform.config.AppPropertiesGia;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class NhipTungKyThiTest {

    private static final Instant BAY_GIO = Instant.parse("2026-10-15T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(BAY_GIO, ZoneOffset.UTC);

    private final ContestGia contests = new ContestGia();
    private final StandingsGia standings = new StandingsGia();

    @Test
    @DisplayName("★ kỳ thi đầu ném lỗi thì kỳ thi sau VẪN được cập nhật bảng xếp hạng")
    void cap_nhat_ky_thi_sau_du_ky_thi_dau_hong() {
        contests.danhSach = List.of(kyThi(1), kyThi(2));
        KhoaGia khoa = new KhoaGia(1L);
        StandingsUpdater updater = new StandingsUpdater(contests, standings, khoa,
                new JudgingGia(), new BusGia(), (h, l, id, ct) -> { }, AppPropertiesGia.macDinh(),
                CLOCK, new TxGia());

        assertThatCode(updater::nhip).doesNotThrowAnyException();

        assertThat(khoa.daKhoa)
                .as("kỳ thi 2 phải tới lượt dù kỳ thi 1 vừa ném")
                .containsExactly(1L, 2L);
    }

    @Test
    @DisplayName("★ kỳ thi đầu ném lỗi thì kỳ thi sau VẪN được chụp đóng băng đúng giờ")
    void chup_ky_thi_sau_du_ky_thi_dau_hong() {
        contests.danhSach = List.of(kyThi(1), kyThi(2));
        standings.nemKhiChup = 1L;
        KhoaGia khoa = new KhoaGia(null);
        BusGia bus = new BusGia();
        FreezeStandingsScheduler nhip = new FreezeStandingsScheduler(contests, standings, khoa,
                new JudgingGia(), bus, AppPropertiesGia.macDinh(), CLOCK, new TxGia());

        assertThatCode(nhip::nhip).doesNotThrowAnyException();

        assertThat(standings.daChup)
                .as("chụp trễ là lộ kết quả sau freeze_at — kỳ thi 2 không được chờ kỳ thi 1")
                .containsExactly(2L);
        assertThat(khoa.daKhoa)
                .as("bản chụp đọc hai bảng bằng hai câu — phải đứng sau khoá của kỳ thi")
                .containsExactly(1L, 2L);
        assertThat(bus.daBao)
                .as("chụp xong thì báo bảng đổi để bỏ bảng 0 điểm trong cache — chụp hỏng thì không báo")
                .containsExactly(2L);
    }

    @Test
    @DisplayName("không đọc được danh sách kỳ thi thì nuốt, không ném ra bộ lập lịch")
    void doc_danh_sach_hong_thi_nuot() {
        contests.nem = true;
        StandingsUpdater updater = new StandingsUpdater(contests, standings, new KhoaGia(null),
                new JudgingGia(), new BusGia(), (h, l, id, ct) -> { }, AppPropertiesGia.macDinh(),
                CLOCK, new TxGia());

        assertThatCode(updater::nhip).doesNotThrowAnyException();
        assertThatCode(new FreezeStandingsScheduler(contests, standings, new KhoaGia(null),
                new JudgingGia(), new BusGia(), AppPropertiesGia.macDinh(), CLOCK,
                new TxGia())::nhip).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ BX-07 · quá ân hạn, không còn bài chờ chấm, nhịp không tính thêm bài nào → chốt bảng")
    void qua_an_han_het_bai_cho_thi_chot() {
        contests.danhSach = List.of(kyThiKetThucTruoc(1, Duration.ofMinutes(10)));

        updater(new JudgingGia()).nhip();

        assertThat(contests.loiGoi).containsExactly("chot 1");
        assertThat(bus.daBao).as("TT-38: tin của bài cuối có thể đã mất, chốt rồi thì bảng không đổi nữa")
                .containsExactly(1L);
    }

    @Test
    @DisplayName("★ BX-07 · quá ân hạn mà còn bài chờ chấm → KHÔNG chốt, nhịp sau cập nhật tiếp")
    void con_bai_cho_cham_thi_khong_chot() {
        contests.danhSach = List.of(kyThiKetThucTruoc(1, Duration.ofMinutes(10)));
        JudgingGia judging = new JudgingGia();
        judging.conBaiCho = true;

        updater(judging).nhip();

        assertThat(contests.loiGoi).isEmpty();
    }

    @Test
    @DisplayName("BX-07 · còn trong ân hạn thì chưa chốt, dù không còn bài nào chờ")
    void trong_an_han_thi_chua_chot() {
        contests.danhSach = List.of(kyThiKetThucTruoc(1, Duration.ofMinutes(1)));

        updater(new JudgingGia()).nhip();

        assertThat(contests.loiGoi).isEmpty();
    }

    @Test
    @DisplayName("★ DB-13 · chốt bảng kỳ thi có đóng băng và bật revealAfterEnd → tự công bố TRƯỚC khi chốt, có audit")
    void chot_bang_thi_tu_cong_bo() {
        contests.danhSach = List.of(kyThiDongBangXong(1, true));

        updater(new JudgingGia()).nhip();

        assertThat(contests.loiGoi).containsExactly("congBo 1", "chot 1");
        assertThat(audit).containsExactly("CONTEST_STANDINGS_REVEALED");
    }

    @Test
    @DisplayName("★ DB-15 · hai nhịp cùng đọc kỳ thi lúc chưa công bố → chỉ nhịp đổi được dòng mới ghi audit")
    void hai_nhip_cung_cong_bo_thi_mot_audit() {
        contests.danhSach = List.of(kyThiDongBangXong(1, true));
        StandingsUpdater updater = updater(new JudgingGia());

        updater.nhip();
        updater.nhip();

        assertThat(contests.loiGoi).containsExactly("congBo 1", "chot 1", "congBo 1", "chot 1");
        assertThat(audit).containsExactly("CONTEST_STANDINGS_REVEALED");
    }

    @Test
    @DisplayName("DB-13 · revealAfterEnd = false → chỉ chốt, bảng chờ ADMIN công bố")
    void tat_tu_cong_bo_thi_chi_chot() {
        contests.danhSach = List.of(kyThiDongBangXong(1, false));

        updater(new JudgingGia()).nhip();

        assertThat(contests.loiGoi).containsExactly("chot 1");
        assertThat(audit).isEmpty();
    }

    private static Contest kyThiDongBangXong(long id, boolean tuCongBo) {
        return new Contest(id, "xong-" + id, "Xong " + id, ContestFormats.tuMa("ICPC"),
                BAY_GIO.minus(Duration.ofHours(3)), BAY_GIO.minus(Duration.ofMinutes(10)),
                BAY_GIO.minus(Duration.ofHours(1)), null, 20, true, tuCongBo, 1L);
    }

    private final List<String> audit = new ArrayList<>();
    private final BusGia bus = new BusGia();

    private StandingsUpdater updater(JudgingGia judging) {
        return new StandingsUpdater(contests, standings, new KhoaGia(null), judging,
                bus, (h, l, id, ct) -> audit.add(h), AppPropertiesGia.macDinh(), CLOCK,
                new TxGia());
    }

    private static Contest kyThiKetThucTruoc(long id, Duration truoc) {
        return new Contest(id, "xong-" + id, "Xong " + id, ContestFormats.tuMa("ICPC"),
                BAY_GIO.minus(Duration.ofHours(3)), BAY_GIO.minus(truoc), null, null,
                20, true, true, 1L);
    }

    private static Contest kyThi(long id) {
        return new Contest(id, "thi-" + id, "Thi " + id, ContestFormats.tuMa("ICPC"),
                BAY_GIO.minus(Duration.ofHours(1)), BAY_GIO.plus(Duration.ofHours(1)),
                BAY_GIO.minus(Duration.ofMinutes(5)), null, 20, true, true, 1L);
    }

    private static final class KhoaGia implements StandingsLock {
        final List<Long> daKhoa = new ArrayList<>();
        final Long nemCho;

        KhoaGia(Long nemCho) {
            this.nemCho = nemCho;
        }

        @Override
        public void khoaKyThi(long contestId) {
            daKhoa.add(contestId);
            if (nemCho != null && nemCho == contestId) {
                throw new IllegalStateException("dữ liệu lạ của contest " + contestId);
            }
        }
    }

    private static final class ContestGia implements ContestRepository {
        List<Contest> danhSach = List.of();
        boolean nem;
        final List<String> loiGoi = new ArrayList<>();

        @Override
        public List<Contest> canCapNhat(Instant bayGio) {
            return doc();
        }

        @Override
        public Optional<Instant> chotBangLuc(long contestId) {
            return Optional.empty();
        }

        @Override
        public void chotBangXepHang(long contestId, Instant luc) {
            loiGoi.add("chot " + contestId);
        }

        @Override
        public List<Contest> canDongBang(Instant bayGio) {
            return doc();
        }

        private List<Contest> doc() {
            if (nem) {
                throw new IllegalStateException("database dỗi");
            }
            return danhSach;
        }

        @Override public Optional<Contest> timTheoId(long c) { throw chuaCan(); }
        @Override public Optional<Contest> timTheoSlug(String s) { throw chuaCan(); }
        @Override public long tao(ContestMoi c) { throw chuaCan(); }
        @Override public List<DeCuaContest> deCua(long c) { return List.of(); }
        @Override public boolean daDangKy(long c, long u) { throw chuaCan(); }
        @Override public void dangKy(long c, long u, Instant l) { throw chuaCan(); }
        @Override public List<Contest> danhSach(Long s, int g) { throw chuaCan(); }
        @Override public boolean congBo(long c, Instant l) {
            boolean lanDau = !loiGoi.contains("congBo " + c);
            loiGoi.add("congBo " + c);
            return lanDau;
        }
    }

    private static final class StandingsGia implements StandingsRepository {
        final List<Long> daChup = new ArrayList<>();
        Long nemKhiChup;

        @Override public long watermark(long c) { return 0; }

        @Override public Optional<Instant> chupDongBangLuc(long c) { return Optional.empty(); }

        @Override
        public void chotBanChup(long c, Instant luc) {
            if (nemKhiChup != null && nemKhiChup == c) {
                throw new IllegalStateException("dữ liệu lạ của contest " + c);
            }
            daChup.add(c);
        }

        @Override public void ghiTongKetDongBang(long c, long u, TongKet t, int p) {
            throw chuaCan();
        }
        @Override public void ghiKetQuaDeDongBang(long c, long u, KetQuaDe k) {
            throw chuaCan();
        }

        @Override public Map<Long, List<KetQuaDe>> ketQuaTheoNguoi(long c, Collection<Long> u) {
            throw chuaCan();
        }
        @Override public void ghiKetQuaDe(long c, long u, KetQuaDe k) { throw chuaCan(); }
        @Override public void ghiTongKet(long c, long u, TongKet t, int p, long b) {
            throw chuaCan();
        }
        @Override public void xoaBangXepHang(long c) { throw chuaCan(); }
        @Override public void xoaCuaNguoi(long c, long u) { throw chuaCan(); }
        @Override public void xoaDongBangCuaNguoi(long c, long u) { throw chuaCan(); }
        @Override public Map<Long, DiemDaLuu> tongKetDaLuu(long c) { return Map.of(); }
        @Override public void ghiDrift(long c, int k, int l, Map<String, Object> ct) { }
        @Override public List<Long> canSoatLech(Instant b, Instant k, Instant c) {
            throw chuaCan();
        }
    }

    private static final class JudgingGia implements JudgingQueries {
        boolean conBaiCho;

        @Override
        public List<ScoredSubmission> baiDaChamLienMach(long c, Instant t, long sau, int gioiHan) {
            return List.of();
        }

        @Override
        public List<ScoredSubmission> baiDaChamTrongContest(long c, long sau, int gioiHan) {
            return List.of();
        }

        @Override
        public boolean conBaiChoChamTrongContest(long contestId, Collection<Long> cacDe) {
            return conBaiCho;
        }

        @Override
        public boolean conBaiLechBoTest(long contestId, long problemId) {
            throw chuaCan();
        }

        @Override
        public boolean baiKeTiepDaChamTruoc(long c, long sau, Instant luc) {
            throw chuaCan();
        }

        @Override
        public List<ScoredSubmission> baiDaChamCuaDe(long c, long p, long sau, int gioiHan) {
            throw chuaCan();
        }

        @Override
        public List<ScoredSubmission> baiDaChamCuaNguoi(long c, long u, Instant t, long sau, int g) {
            throw chuaCan();
        }

        @Override
        public java.util.Optional<BaiTrongKyThi> kyThiCuaBai(long submissionId) {
            throw chuaCan();
        }
    }

    private static final class BusGia implements StandingsEventBus {
        final List<Long> daBao = new ArrayList<>();

        @Override public void bangDaDoi(long contestId) { daBao.add(contestId); }
        @Override public AutoCloseable subscribe(long contestId, Runnable khiDoi) {
            throw chuaCan();
        }
    }

    private static final class TxGia implements PlatformTransactionManager {
        @Override public TransactionStatus getTransaction(TransactionDefinition d) {
            return new SimpleTransactionStatus();
        }
        @Override public void commit(TransactionStatus s) { }
        @Override public void rollback(TransactionStatus s) { }
    }

    private static UnsupportedOperationException chuaCan() {
        return new UnsupportedOperationException("Không thuộc phạm vi test này");
    }
}
