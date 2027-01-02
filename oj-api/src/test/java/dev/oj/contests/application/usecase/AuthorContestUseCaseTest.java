package dev.oj.contests.application.usecase;

import dev.oj.contests.application.port.ContestAuthoringRepository;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.ContestFormats;
import dev.oj.contests.domain.ContestsException;
import dev.oj.platform.config.AppPropertiesGia;
import dev.oj.platform.contest.ContestWindowQuery;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.Role;
import dev.oj.problems.application.port.ProblemAuthoringRepository;
import dev.oj.problems.application.usecase.AuthorProblemUseCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthorContestUseCaseTest {

    private static final Instant BAY_GIO = Instant.parse("2026-09-23T10:00:00Z");
    private static final long KY_CUA_CHU = 10L;
    private static final long CHU = 2L;
    private static final long KE_KHAC = 7L;

    private final ContestRepository kyThi = mock(ContestRepository.class);
    private final SoanKyThiGia soan = new SoanKyThiGia();
    private final DeGia de = new DeGia();
    private final List<String> audit = new ArrayList<>();
    private final LichThiGia lichThi = new LichThiGia();

    private AuthorContestUseCase useCase(CurrentUser nguoiGoi) {
        Clock dongHo = Clock.fixed(BAY_GIO, ZoneOffset.UTC);
        var authorProblem = new AuthorProblemUseCase(() -> nguoiGoi, de,
                (h, l, id, ct) -> { }, lichThi, dongHo);
        return new AuthorContestUseCase(() -> nguoiGoi, kyThi, soan, authorProblem,
                (h, l, id, ct) -> audit.add(h + " " + l + "/" + id + " đề " + ct.get("problemId")),
                AppPropertiesGia.macDinh(), dongHo);
    }

    @Test
    @DisplayName("★ NGƯỜI GỌI — không phải chủ kỳ thi — là thứ đi tới tận câu SQL")
    void nguoi_goi_di_toi_cau_sql() {
        useCase(new CurrentUser(CHU, "setter", Role.SETTER)).themDe(KY_CUA_CHU, 1L, "A", 100);
        useCase(new CurrentUser(3L, "admin", Role.ADMIN)).themDe(KY_CUA_CHU, 1L, "B", 100);

        assertThat(soan.loiGoi).containsExactly("themDe 10/1 bởi 2 admin=false",
                "themDe 10/1 bởi 3 admin=true");
    }

    @Test
    @DisplayName("★ ADMIN đã bị hạ vì chưa bật 2FA KHÔNG mang quyền admin xuống SQL (ADR 017)")
    void admin_da_ha_khong_mang_quyen_xuong_sql() {
        var daHa = new CurrentUser(3L, "admin", Role.SETTER, true);

        assertThatThrownBy(() -> useCase(daHa).themDe(KY_CUA_CHU, 1L, "A", 100))
                .hasFieldOrPropertyWithValue("code", "contest.khong_tim_thay");
    }

    @Test
    @DisplayName("★ kỳ thi của người khác → 404 TRƯỚC khi soạn đề: không sinh ra đề nào")
    void soan_de_rieng_kiem_quyen_truoc_khi_tao_de() {
        var keKhac = useCase(new CurrentUser(KE_KHAC, "ke-khac", Role.SETTER));

        assertThatThrownBy(() -> keKhac.soanDeRieng(KY_CUA_CHU, lenhDe(), "A", 100))
                .hasFieldOrPropertyWithValue("code", "contest.khong_tim_thay");
        assertThat(de.soLanTao).isZero();
        assertThat(soan.loiGoi).isEmpty();
    }

    @Test
    @DisplayName("kỳ thi của người khác → 404 trước cả lỗi nhãn: không nói gì về kỳ thi ấy")
    void quyen_dung_truoc_moi_phep_kiem_khac() {
        var keKhac = useCase(new CurrentUser(KE_KHAC, "ke-khac", Role.SETTER));

        assertThatThrownBy(() -> keKhac.themDe(KY_CUA_CHU, 1L, "nhãn sai", -5))
                .hasFieldOrPropertyWithValue("code", "contest.khong_tim_thay");
    }

    @Test
    @DisplayName("gỡ đề khỏi kỳ thi của người khác → 404, không gọi tới câu DELETE")
    void go_de_ky_thi_nguoi_khac() {
        var keKhac = useCase(new CurrentUser(KE_KHAC, "ke-khac", Role.SETTER));

        assertThatThrownBy(() -> keKhac.goDeKhoiKyThi(KY_CUA_CHU, 1L))
                .hasFieldOrPropertyWithValue("code", "contest.khong_tim_thay");
        assertThat(soan.loiGoi).isEmpty();
    }

    @Test
    @DisplayName("★ AT-10 · nhãn A · Z · AA · ZZ được; a · AAA · 1 · rỗng → 400 contest.nhan_khong_hop_le")
    void at10_nhan_de() {
        var chu = useCase(new CurrentUser(CHU, "setter", Role.SETTER));
        for (String nhan : List.of("A", "Z", "AA", "ZZ")) {
            chu.themDe(KY_CUA_CHU, 1L, nhan, 100);
        }

        for (String nhan : List.of("a", "AAA", "1", "")) {
            assertThatThrownBy(() -> chu.themDe(KY_CUA_CHU, 1L, nhan, 100))
                    .as("nhãn '%s'", nhan)
                    .hasFieldOrPropertyWithValue("code", "contest.nhan_khong_hop_le");
        }
        assertThat(soan.loiGoi).as("chỉ 4 nhãn hợp lệ xuống tới SQL").hasSize(4);
    }

    @Test
    @DisplayName("★ AT-14 · đề đã nằm trong kỳ thi khác chồng khung giờ → 400 contest.de_trung_khung_gio, không gắn")
    void at14_de_trong_ky_thi_chong_gio() {
        soan.chongGio = true;
        var chu = useCase(new CurrentUser(CHU, "setter", Role.SETTER));

        assertThatThrownBy(() -> chu.themDe(KY_CUA_CHU, 1L, "A", 100))
                .hasFieldOrPropertyWithValue("code", "contest.de_trung_khung_gio");
        assertThat(soan.loiGoi).isEmpty();
    }

    @Test
    @DisplayName("★ AT-11 · điểm của đề 0 → 400 contest.diem_khong_hop_le; 1 thì được")
    void at11_diem_de() {
        var chu = useCase(new CurrentUser(CHU, "setter", Role.SETTER));

        assertThatThrownBy(() -> chu.themDe(KY_CUA_CHU, 1L, "A", 0))
                .hasFieldOrPropertyWithValue("code", "contest.diem_khong_hop_le");
        chu.themDe(KY_CUA_CHU, 1L, "A", 1);

        assertThat(soan.loiGoi).hasSize(1);
    }

    @Test
    @DisplayName("★ AT-19 · gỡ một đề không nằm trong kỳ thi → 400 contest.de_khong_trong_ky_thi, không ghi audit")
    void at19_go_de_khong_co_trong_ky_thi() {
        soan.coDe = false;

        assertThatThrownBy(() -> useCase(new CurrentUser(CHU, "setter", Role.SETTER))
                .goDeKhoiKyThi(KY_CUA_CHU, 1L))
                .hasFieldOrPropertyWithValue("code", "contest.de_khong_trong_ky_thi");

        assertThat(audit).isEmpty();
    }

    @Test
    @DisplayName("★ AT-20 · gắn đề, soạn đề riêng, gỡ đề: mỗi thao tác đúng một dòng audit trỏ vào kỳ thi và mang id đề; thao tác bị từ chối thì không có dòng nào")
    void at20_audit_tung_thao_tac() {
        var chu = useCase(new CurrentUser(CHU, "setter", Role.SETTER));

        chu.themDe(KY_CUA_CHU, 5L, "A", 100);
        long deMoi = chu.soanDeRieng(KY_CUA_CHU, lenhDe(), "B", 100);
        chu.goDeKhoiKyThi(KY_CUA_CHU, 5L);
        assertThatThrownBy(() -> chu.themDe(KY_CUA_CHU, 6L, "sai", 100))
                .hasFieldOrPropertyWithValue("code", "contest.nhan_khong_hop_le");

        assertThat(audit).containsExactly("CONTEST_PROBLEM_ADDED contest/10 đề 5",
                "CONTEST_PROBLEM_AUTHORED contest/10 đề " + deMoi,
                "CONTEST_PROBLEM_REMOVED contest/10 đề 5");
    }

    @Test
    @DisplayName("★ TR-02 · gỡ đề riêng khỏi kỳ thi cuối cùng của nó → về DRAFT, dù chủ đề là người khác; đề mượn hoặc đề còn ở kỳ thi khác → giữ nguyên trạng thái")
    void tr02_go_de_rieng_ve_ban_nhap() {
        when(kyThi.deCua(KY_CUA_CHU)).thenReturn(List.of(
                new ContestRepository.DeCuaContest(5L, "RIENG", "A", 100, true),
                new ContestRepository.DeCuaContest(6L, "MUON", "B", 100, false)));
        var chu = useCase(new CurrentUser(CHU, "setter", Role.SETTER));

        chu.goDeKhoiKyThi(KY_CUA_CHU, 6L);
        lichThi.conKyThiKhac = true;
        chu.goDeKhoiKyThi(KY_CUA_CHU, 5L);
        assertThat(de.doiTrangThai).isEmpty();

        lichThi.conKyThiKhac = false;
        chu.goDeKhoiKyThi(KY_CUA_CHU, 5L);
        assertThat(de.doiTrangThai).containsExactly("5 DRAFT bởi 2 admin=true");
    }

    private static AuthorProblemUseCase.Command lenhDe() {
        return new AuthorProblemUseCase.Command("DE-MOI", "Đề mới", "x", 1000, 262_144,
                dev.oj.contract.CheckerType.TOKEN, null,
                dev.oj.contract.ScoringMode.ALL_OR_NOTHING,
                dev.oj.problems.domain.FeedbackLevel.TEST_INDEX, false);
    }

    private static final class SoanKyThiGia implements ContestAuthoringRepository {
        final List<String> loiGoi = new ArrayList<>();
        boolean chongGio;
        boolean coDe = true;

        @Override
        public boolean deNamTrongKyThiChongGio(long c, long p, long nguoiGoi, boolean laAdmin) {
            return chongGio;
        }

        @Override
        public Optional<Contest> timDeSoan(long contestId, long nguoiGoi, boolean laAdmin) {
            if (contestId != KY_CUA_CHU || !(nguoiGoi == CHU || laAdmin)) {
                return Optional.empty();
            }
            return Optional.of(new Contest(contestId, "ky", "Kỳ thi", ContestFormats.tuMa("ICPC"),
                    BAY_GIO.plus(Duration.ofHours(1)), BAY_GIO.plus(Duration.ofHours(4)),
                    null, null, 20, true, true, CHU));
        }

        @Override
        public void themDe(long c, long p, String l, int d, long nguoiGoi, boolean laAdmin) {
            if (timDeSoan(c, nguoiGoi, laAdmin).isEmpty()) {
                throw ContestsException.khongHopLe("contest.de_khong_ton_tai", "fake");
            }
            loiGoi.add("themDe " + c + "/" + p + " bởi " + nguoiGoi + " admin=" + laAdmin);
        }

        @Override
        public void themDeSoanRieng(long c, long p, String l, int d, long nguoiGoi,
                                    boolean laAdmin) {
            loiGoi.add("themDeSoanRieng " + c + "/" + p + " bởi " + nguoiGoi);
        }

        @Override
        public boolean goDe(long c, long p, long nguoiGoi, boolean laAdmin) {
            loiGoi.add("goDe " + c + "/" + p + " bởi " + nguoiGoi);
            return coDe;
        }
    }

    private static final class DeGia implements ProblemAuthoringRepository {
        final List<String> doiTrangThai = new ArrayList<>();
        int soLanTao;

        @Override
        public long taoMoi(NewProblem problem) {
            return ++soLanTao;
        }

        @Override public Optional<dev.oj.problems.domain.Problem> findForAuthor(
                String code, long r, boolean a) { throw new UnsupportedOperationException(); }
        @Override public Optional<dev.oj.problems.domain.Problem> findForAuthorById(
                long id, long r, boolean a) { throw new UnsupportedOperationException(); }
        @Override public boolean capNhat(long id, ProblemEdit s, long r, boolean a) {
            throw new UnsupportedOperationException();
        }
        @Override public boolean coBaiNop(long problemId) {
            throw new UnsupportedOperationException();
        }
        @Override public boolean xoa(long id, long r, boolean a) {
            throw new UnsupportedOperationException();
        }
        @Override public boolean doiTrangThai(long id, dev.oj.problems.domain.ProblemStatus m,
                                              long r, boolean a, Instant luc) {
            return doiTrangThai.add(id + " " + m + " bởi " + r + " admin=" + a);
        }
    }

    private static final class LichThiGia implements ContestWindowQuery {
        boolean conKyThiKhac;

        @Override public OptionalLong contestDangChayChuaDe(long p) { return OptionalLong.empty(); }
        @Override public boolean deThuocKyThiChuaChot(long p) { return false; }
        @Override public boolean coKyThiDangChay() { return false; }
        @Override public boolean deBiKhoaBoiLichThi(long p, Long u, boolean r) { return false; }
        @Override public List<Long> deBiKhoaChoNguoiXem(Long u) { return List.of(); }
        @Override public boolean deNamTrongKyThiNaoDo(long p) { return conKyThiKhac; }
    }
}
