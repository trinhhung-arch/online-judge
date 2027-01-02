package dev.oj.contests.application.usecase;

import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.usecase.ListContestsUseCase.TrangThai;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.ContestFormats;
import dev.oj.platform.config.AppPropertiesGia;
import dev.oj.platform.security.AuthorizationException;
import dev.oj.platform.security.CurrentUserProvider;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.Role;
import dev.oj.platform.web.CursorPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class XemKyThiTest {

    private static final Instant BAT_DAU = Instant.parse("2026-12-26T08:00:00Z");
    private static final Instant KET_THUC = BAT_DAU.plus(Duration.ofHours(5));
    private static final Duration MOT_NANO = Duration.ofNanos(1);

    private static final CurrentUser KHACH = null;
    private static final CurrentUser THI_SINH = new CurrentUser(1L, "dev", Role.USER);
    private static final CurrentUser CHU = new CurrentUser(2L, "setter", Role.SETTER);
    private static final CurrentUser ADMIN = new CurrentUser(3L, "admin", Role.ADMIN);
    private static final CurrentUser ADMIN_BI_HA =
            new CurrentUser(3L, "admin", Role.SETTER, true);
    private static final CurrentUser SETTER_KHAC = new CurrentUser(7L, "setter-khac", Role.SETTER);

    private final KyThiGia kyThi = new KyThiGia();

    private GetContestUseCase.ChiTiet xem(CurrentUser ai, Instant luc, String slug) {
        CurrentUserProvider danhTinh = () -> {
            if (ai == null) {
                throw AuthorizationException.chuaDangNhap();
            }
            return ai;
        };
        return new GetContestUseCase(danhTinh, kyThi, Clock.fixed(luc, ZoneOffset.UTC))
                .theoSlug(slug);
    }

    private CursorPage<ListContestsUseCase.TomTat> danhSach(Instant luc, String cursor,
                                                            Integer size) {
        return new ListContestsUseCase(kyThi, AppPropertiesGia.macDinh(),
                Clock.fixed(luc, ZoneOffset.UTC)).thucHien(cursor, size);
    }

    @Test
    @DisplayName("★ KG-11 · trang kỳ thi trước giờ mở: khách, thí sinh đã đăng ký, SETTER khác, ADMIN chưa bật 2FA không thấy đề — máy chủ còn không đọc danh sách đề; từ đúng giờ mở thì ai cũng thấy")
    void kg11_ai_thay_danh_sach_de() {
        Instant sapMo = BAT_DAU.minus(MOT_NANO);
        for (CurrentUser ai : Arrays.asList(KHACH, THI_SINH, SETTER_KHAC, ADMIN_BI_HA)) {
            assertThat(xem(ai, sapMo, "thi-thu")).as("%s, sắp mở", ai).satisfies(ct -> {
                assertThat(ct.cacDe()).isEmpty();
                assertThat(ct.duocSoan()).isFalse();
            });
        }
        assertThat(kyThi.soLanDocDe).as("đề chưa mở không được rời kho dữ liệu").isZero();

        for (CurrentUser ai : List.of(CHU, ADMIN)) {
            assertThat(xem(ai, sapMo, "thi-thu")).as("%s, sắp mở", ai).satisfies(ct -> {
                assertThat(ct.cacDe()).hasSize(1);
                assertThat(ct.duocSoan()).isTrue();
            });
        }
        for (CurrentUser ai : Arrays.asList(KHACH, THI_SINH, SETTER_KHAC, ADMIN_BI_HA, CHU)) {
            assertThat(xem(ai, BAT_DAU, "thi-thu").cacDe()).as("%s, đúng giờ mở", ai).hasSize(1);
        }
    }

    @Test
    @DisplayName("★ DK-09 · cờ 'đã đăng ký' trên trang kỳ thi theo đúng người xem: thí sinh đã đăng ký thì có; người khác và khách thì không")
    void dk09_co_da_dang_ky() {
        assertThat(xem(THI_SINH, BAT_DAU, "thi-thu").daDangKy()).isTrue();
        assertThat(xem(SETTER_KHAC, BAT_DAU, "thi-thu").daDangKy()).isFalse();
        assertThat(xem(KHACH, BAT_DAU, "thi-thu").daDangKy()).isFalse();
    }

    @Test
    @DisplayName("★ KG-12 · mã kỳ thi có khoảng trắng hai đầu vẫn mở được; null, rỗng, toàn khoảng trắng và mã lạ → cùng 404 contest.khong_tim_thay")
    void kg12_ma_ky_thi() {
        assertThat(xem(KHACH, BAT_DAU, "  thi-thu ").contest().id()).isEqualTo(1L);
        for (String slug : Arrays.asList(null, "", "   ", "khong-co")) {
            assertThatThrownBy(() -> xem(KHACH, BAT_DAU, slug)).as("mã '%s'", slug)
                    .hasFieldOrPropertyWithValue("code", "contest.khong_tim_thay");
        }
    }

    @Test
    @DisplayName("★ KG-10 · trạng thái trong lịch thi đổi đúng ở hai mốc và luôn khớp với luật khoá đề của Contest")
    void kg10_trang_thai_trong_lich() {
        Contest c = kyThi.motKyThi(1L);

        assertThat(TrangThai.cua(c, BAT_DAU.minus(MOT_NANO))).isEqualTo(TrangThai.SAP_DIEN_RA);
        assertThat(TrangThai.cua(c, BAT_DAU)).isEqualTo(TrangThai.DANG_CHAY);
        assertThat(TrangThai.cua(c, KET_THUC.minus(MOT_NANO))).isEqualTo(TrangThai.DANG_CHAY);
        assertThat(TrangThai.cua(c, KET_THUC)).isEqualTo(TrangThai.DA_KET_THUC);
        for (Instant luc : List.of(BAT_DAU.minus(MOT_NANO), BAT_DAU, KET_THUC.minus(MOT_NANO),
                KET_THUC)) {
            assertThat(TrangThai.cua(c, luc) == TrangThai.DANG_CHAY).as("%s", luc)
                    .isEqualTo(c.dangChay(luc));
        }
    }

    @Test
    @DisplayName("★ KG-13 · lịch thi: thiếu size, 0 hay âm → 20 dòng; quá trần → 50, không lỗi; vừa đủ một trang thì không có trang sau; đi hết các trang không sót không lặp")
    void kg13_phan_trang_lich_thi() {
        kyThi.soKyThi = 120;
        for (Integer size : Arrays.asList(null, 0, -5)) {
            assertThat(danhSach(BAT_DAU, null, size).items()).as("size %s", size).hasSize(20);
        }
        assertThat(danhSach(BAT_DAU, null, 1000).items()).hasSize(50);
        for (String cursor : Arrays.asList(null, "", "  ", "abc", "1.5")) {
            assertThat(danhSach(BAT_DAU, cursor, 1).items()).as("cursor '%s'", cursor)
                    .extracting(ListContestsUseCase.TomTat::id).containsExactly(120L);
        }

        List<Long> daThay = new ArrayList<>();
        String cursor = null;
        do {
            var trang = danhSach(BAT_DAU, cursor, 50);
            trang.items().forEach(t -> daThay.add(t.id()));
            cursor = trang.nextCursor();
        } while (cursor != null);
        assertThat(daThay).hasSize(120).doesNotHaveDuplicates();

        kyThi.soKyThi = 50;
        assertThat(danhSach(BAT_DAU, null, 50)).satisfies(trang -> {
            assertThat(trang.items()).hasSize(50);
            assertThat(trang.hasMore()).as("vừa đủ một trang").isFalse();
        });
    }

    private static final class KyThiGia implements ContestRepository {

        int soKyThi = 1;
        int soLanDocDe;

        Contest motKyThi(long id) {
            return new Contest(id, "thi-thu", "Thi thử", ContestFormats.tuMa("ICPC"), BAT_DAU,
                    KET_THUC, null, null, 20, true, true, CHU.id());
        }

        @Override
        public Optional<Contest> timTheoSlug(String slug) {
            return slug.equals("thi-thu") ? Optional.of(motKyThi(1L)) : Optional.empty();
        }

        @Override
        public List<DeCuaContest> deCua(long contestId) {
            soLanDocDe++;
            return List.of(new DeCuaContest(1L, "A-PLUS-B", "A", 100, false));
        }

        @Override
        public boolean daDangKy(long contestId, long userId) {
            return userId == THI_SINH.id();
        }

        @Override
        public List<Contest> danhSach(Long sauId, int gioiHan) {
            long tu = sauId == null ? soKyThi : sauId - 1;
            return LongStream.iterate(tu, id -> id > 0, id -> id - 1).limit(gioiHan)
                    .mapToObj(this::motKyThi).toList();
        }

        @Override public Optional<Contest> timTheoId(long c) { throw chuaCan(); }
        @Override public long tao(ContestMoi c) { throw chuaCan(); }
        @Override public void dangKy(long c, long u, Instant l) { throw chuaCan(); }
        @Override public List<Contest> canCapNhat(Instant b) { throw chuaCan(); }
        @Override public Optional<Instant> chotBangLuc(long c) { throw chuaCan(); }
        @Override public void chotBangXepHang(long c, Instant l) { throw chuaCan(); }
        @Override public List<Contest> canDongBang(Instant b) { throw chuaCan(); }
        @Override public boolean congBo(long c, Instant l) { throw chuaCan(); }
    }

    private static UnsupportedOperationException chuaCan() {
        return new UnsupportedOperationException("Không thuộc phạm vi test này");
    }
}
