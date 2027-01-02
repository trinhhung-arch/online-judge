package dev.oj.problems.application.usecase;

import dev.oj.platform.security.AuthorizationException;
import dev.oj.platform.security.CurrentUserProvider;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.Role;
import dev.oj.platform.web.CursorPage;
import dev.oj.problems.application.port.ProblemRepository;
import dev.oj.problems.domain.Problem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ListProblemsUseCaseTest {

    private static final CurrentUserProvider KHACH = () -> {
        throw AuthorizationException.chuaDangNhap();
    };

    private final KhoCongKhaiGia kho = new KhoCongKhaiGia();
    private final KhoDeGia lichThi = new KhoDeGia();

    private ListProblemsUseCase la(CurrentUserProvider nguoiGoi) {
        return new ListProblemsUseCase(nguoiGoi, kho, lichThi);
    }

    private ListProblemsUseCase la(long id, Role vaiTro) {
        return la(() -> new CurrentUser(id, "nguoi-" + id, vaiTro));
    }

    @ParameterizedTest(name = "cursor \"{0}\" → {1}")
    @CsvSource({"5, 5", "' 5 ', 5", "0, 0", "-1, -1", "9223372036854775807, 9223372036854775807"})
    @DisplayName("★ LD-09 · con trỏ là một số nguyên → đi thẳng tới câu truy vấn")
    void ld09_con_tro_hop_le(String conTro, long mongDoi) {
        la(KHACH).thucHien(null, null, conTro, 20);

        assertThat(kho.conTro).isEqualTo(mongDoi);
        assertThat(kho.size).isEqualTo(20);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("LD-09 · không có con trỏ hoặc con trỏ trống → trang đầu")
    void ld09_con_tro_trong(String conTro) {
        la(KHACH).thucHien(null, null, conTro, 20);

        assertThat(kho.conTro).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1.5", "1e3", "12abc", "0x10", "9223372036854775808", "1;--", "null"})
    @DisplayName("★ LD-10 · con trỏ hỏng hoặc vượt khoảng long → problem.cursor_khong_hop_le, không chạy truy vấn nào")
    void ld10_con_tro_hong(String conTro) {
        assertThatThrownBy(() -> la(KHACH).thucHien(null, null, conTro, 20))
                .hasFieldOrPropertyWithValue("code", "problem.cursor_khong_hop_le");
        assertThat(kho.loc).isNull();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("★ LD-05 · khách lọc \"đã giải\" hay \"chưa giải\" đều bị từ chối rõ ràng, không nhận một danh sách sai")
    void ld05_khach_loc_da_giai(boolean daGiai) {
        assertThatThrownBy(() -> la(KHACH).thucHien(null, daGiai, null, 20))
                .hasFieldOrPropertyWithValue("code", "problem.loc_da_giai_can_dang_nhap");
        assertThat(kho.loc).isNull();
    }

    @Test
    @DisplayName("★ LD-07 · tag được bỏ khoảng trắng hai đầu; tag trống coi như không lọc")
    void ld07_tag() {
        la(1L, Role.USER).thucHien(" dp ", true, null, 20);
        assertThat(kho.loc.tagSlug()).isEqualTo("dp");
        assertThat(kho.loc.requesterId()).isEqualTo(1L);
        assertThat(kho.loc.daGiaiBoi()).isTrue();

        la(1L, Role.USER).thucHien("  ", null, null, 20);
        assertThat(kho.loc.tagSlug()).isNull();
        assertThat(kho.loc.daGiaiBoi()).isNull();
    }

    @Test
    @DisplayName("★ LD-15 · đề bị khoá theo lịch thi được loại ngay trong truy vấn với mọi người trừ ADMIN; danh sách loại không bao giờ rỗng")
    void ld15_de_bi_khoa() {
        lichThi.idBiKhoa = List.of(8L, 9L);

        la(KHACH).thucHien(null, null, null, 20);
        assertThat(kho.loc.idBiKhoa()).containsExactlyInAnyOrder(0L, 8L, 9L);
        assertThat(kho.loc.requesterId()).isNull();

        la(2L, Role.SETTER).thucHien(null, null, null, 20);
        assertThat(kho.loc.idBiKhoa()).containsExactlyInAnyOrder(0L, 8L, 9L);

        la(3L, Role.ADMIN).thucHien(null, null, null, 20);
        assertThat(kho.loc.idBiKhoa()).containsExactly(0L);
    }

    @Test
    @DisplayName("★ BM-122 · đề đang khoá chỉ hiện với chủ đề còn quyền soạn; bị hạ xuống USER thì danh sách coi như người khác")
    void de_bi_khoa_cua_chinh_minh() {
        la(2L, Role.SETTER).thucHien(null, null, null, 20);
        assertThat(kho.loc.nguoiRaDe()).isEqualTo(2L);

        la(2L, Role.USER).thucHien(null, null, null, 20);
        assertThat(kho.loc.nguoiRaDe()).isNull();
        assertThat(kho.loc.requesterId()).as("vẫn phải biết ai hỏi, để tô đúng bài đã giải").isEqualTo(2L);

        la(KHACH).thucHien(null, null, null, 20);
        assertThat(kho.loc.nguoiRaDe()).isNull();
    }

    private static final class KhoCongKhaiGia implements ProblemRepository {
        private ListFilter loc;
        private Long conTro;
        private int size;

        @Override
        public CursorPage<ProblemListItem> danhSachDaXuatBan(ListFilter loc, Long cursor, int size) {
            this.loc = loc;
            this.conTro = cursor;
            this.size = size;
            return CursorPage.last(List.of());
        }

        @Override
        public Optional<Problem> findPublishedByCode(String code) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Problem> findPublishedById(long id) {
            throw new UnsupportedOperationException();
        }
    }
}
