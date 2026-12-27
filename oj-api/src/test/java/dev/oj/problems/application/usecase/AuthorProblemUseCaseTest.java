package dev.oj.problems.application.usecase;

import dev.oj.contract.CheckerType;
import dev.oj.contract.ScoringMode;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.Role;
import dev.oj.problems.application.StatementService;
import dev.oj.problems.application.usecase.AuthorProblemUseCase.Command;
import dev.oj.problems.domain.FeedbackLevel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static dev.oj.problems.application.usecase.KhoDeGia.CHU;
import static dev.oj.problems.application.usecase.KhoDeGia.DE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class AuthorProblemUseCaseTest {

    private static final Instant BAY_GIO = Instant.parse("2026-12-27T03:00:00Z");
    private static final CurrentUser CHU_DE = new CurrentUser(CHU, "setter", Role.SETTER);
    private static final CurrentUser SETTER_KHAC = new CurrentUser(7L, "khac", Role.SETTER);
    private static final CurrentUser ADMIN = new CurrentUser(3L, "admin", Role.ADMIN);
    private static final CurrentUser ADMIN_DA_HA = new CurrentUser(3L, "admin", Role.SETTER, true);

    private final KhoDeGia kho = new KhoDeGia();
    private final List<String> audit = new ArrayList<>();

    private AuthorProblemUseCase la(CurrentUser nguoiGoi) {
        return new AuthorProblemUseCase(() -> nguoiGoi, kho,
                (viec, loai, id, chiTiet) -> audit.add(viec + " " + loai + " " + id + " " + chiTiet),
                kho, Clock.fixed(BAY_GIO, ZoneOffset.UTC));
    }

    private static Command lenh(String ma, String tieuDe, String deBai, int ms, int kb, CheckerType checker,
                                BigDecimal epsilon, ScoringMode cachTinh, FeedbackLevel phanHoi) {
        return new Command(ma, tieuDe, deBai, ms, kb, checker, epsilon, cachTinh, phanHoi, true);
    }

    private static Command hopLe(String ma) {
        return lenh(ma, "  Tổng hai số ", "Cho $a$, $b$.\n", 2000, 65_536, CheckerType.FLOAT,
                new BigDecimal("0.001"), ScoringMode.ALL_OR_NOTHING, FeedbackLevel.NONE);
    }

    @Test
    @DisplayName("★ RD-01 · tạo đề: chủ đề là người gọi, tiêu đề bỏ khoảng trắng thừa, đề bài giữ nguyên, hash khớp đề bài")
    void rd01_tao() {
        assertThat(la(SETTER_KHAC).tao(hopLe("TONG-2-SO"))).isEqualTo(DE);

        assertThat(kho.deMoi.ownerId()).isEqualTo(7L);
        assertThat(kho.deMoi.title()).isEqualTo("Tổng hai số");
        assertThat(kho.deMoi.statementMd()).isEqualTo("Cho $a$, $b$.\n");
        assertThat(kho.deMoi.statementHash()).isEqualTo(StatementService.bam("Cho $a$, $b$.\n"));
        assertThat(kho.deMoi.checkerEpsilon()).isEqualByComparingTo("0.001");
        assertThat(audit).containsExactly("PROBLEM_CREATED problem 42 {code=TONG-2-SO}");
    }

    static Stream<Arguments> lenhHong() {
        BigDecimal e = new BigDecimal("0.001");
        CheckerType f = CheckerType.FLOAT;
        ScoringMode tron = ScoringMode.ALL_OR_NOTHING;
        FeedbackLevel muc = FeedbackLevel.NONE;
        return Stream.of(
                arguments("problem.tieu_de_khong_hop_le", lenh("AB", " ", "x", 1000, 65_536, f, e, tron, muc)),
                arguments("problem.de_bai_rong", lenh("AB", "t", " ", 1000, 65_536, f, e, tron, muc)),
                arguments("problem.gioi_han_thoi_gian", lenh("AB", "t", "x", 99, 65_536, f, e, tron, muc)),
                arguments("problem.gioi_han_bo_nho", lenh("AB", "t", "x", 1000, 16_383, f, e, tron, muc)),
                arguments("problem.thieu_epsilon", lenh("AB", "t", "x", 1000, 65_536, f, null, tron, muc)),
                arguments("problem.thieu_truong", lenh("AB", "t", "x", 1000, 65_536, null, null, tron, muc)),
                arguments("problem.thieu_truong", lenh("AB", "t", "x", 1000, 65_536, f, e, null, muc)),
                arguments("problem.thieu_truong", lenh("AB", "t", "x", 1000, 65_536, f, e, tron, null)),
                arguments("problem.chua_co_nhom_test",
                        lenh("AB", "t", "x", 1000, 65_536, f, e, ScoringMode.SUBTASK, muc)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("lenhHong")
    @DisplayName("★ RD-11 · SD-04 · sai một trường bất kỳ → cả tạo lẫn sửa đều dừng trước khi ghi, không có dòng audit nào")
    void rd11_sai_mot_truong_thi_khong_ghi(String ma, Command lenh) {
        assertThatThrownBy(() -> la(CHU_DE).tao(lenh)).hasFieldOrPropertyWithValue("code", ma);
        assertThatThrownBy(() -> la(CHU_DE).sua(DE, lenh)).hasFieldOrPropertyWithValue("code", ma);

        assertThat(kho.daGhi).isEmpty();
        assertThat(audit).isEmpty();
    }

    @Test
    @DisplayName("RD-12 · mã đề có khoảng trắng hai đầu → từ chối lúc tạo, không tự cắt")
    void rd12_ma_co_khoang_trang() {
        assertThatThrownBy(() -> la(CHU_DE).tao(hopLe(" AB ")))
                .hasFieldOrPropertyWithValue("code", "problem.ma_khong_hop_le");
        assertThat(kho.daGhi).isEmpty();
    }

    @Test
    @DisplayName("★ SD-01 · QD-06 · sửa đề: người gọi và quyền ADMIN đi tới tận câu SQL; ADMIN chưa bật hai lớp không mang quyền ADMIN xuống")
    void sd01_nguoi_goi_di_toi_cau_sql() {
        la(CHU_DE).sua(DE, hopLe("BO-QUA"));
        la(ADMIN).sua(DE, hopLe("BO-QUA"));
        la(ADMIN_DA_HA).sua(DE, hopLe("BO-QUA"));

        assertThat(kho.daGhi).containsExactly("sửa 42 bởi 2 admin=false", "sửa 42 bởi 3 admin=true",
                "sửa 42 bởi 3 admin=false");
        assertThat(kho.banSua.title()).isEqualTo("Tổng hai số");
        assertThat(kho.banSua.timeLimitMs()).isEqualTo(2000);
        assertThat(kho.banSua.statementHash()).isEqualTo(StatementService.bam("Cho $a$, $b$.\n"));
    }

    @Test
    @DisplayName("★ SD-05 · KD-01 · đề thuộc kỳ thi chưa chốt bảng → sửa và gỡ đều 409, không ghi, không audit")
    void sd05_dang_trong_ky_thi() {
        kho.kyThiChuaChot = true;

        for (Runnable viec : List.<Runnable>of(() -> la(CHU_DE).sua(DE, hopLe("AB")), () -> la(ADMIN).sua(DE, hopLe("AB")),
                () -> la(CHU_DE).goXuong(DE), () -> la(ADMIN).goXuong(DE))) {
            assertThatThrownBy(viec::run).hasFieldOrPropertyWithValue("code", "problem.dang_trong_ky_thi");
        }
        assertThat(kho.daGhi).isEmpty();
        assertThat(audit).isEmpty();
    }

    @Test
    @DisplayName("★ QD-03 · không phải chủ đề → problem.not_found ở mọi thao tác đọc rồi mới ghi, và không có gì được ghi")
    void qd03_khong_phai_chu_de() {
        for (Runnable viec : List.<Runnable>of(() -> la(SETTER_KHAC).doc(DE), () -> la(SETTER_KHAC).xuatBan(DE),
                () -> la(SETTER_KHAC).goXuong(DE), () -> la(SETTER_KHAC).xoa(DE),
                () -> la(ADMIN_DA_HA).xoa(DE), () -> la(ADMIN).xoa(DE + 1))) {
            assertThatThrownBy(viec::run).hasFieldOrPropertyWithValue("code", "problem.not_found");
        }
        assertThat(kho.daGhi).isEmpty();
        assertThat(audit).isEmpty();
    }

    @Test
    @DisplayName("★ SD-08 · XD-08 · đề biến mất giữa lúc kiểm và lúc ghi → problem.not_found, không có dòng audit cho việc chưa xảy ra")
    void sd08_bien_mat_luc_ghi() {
        kho.bienMatLucGhi = true;

        for (Runnable viec : List.<Runnable>of(() -> la(CHU_DE).sua(DE, hopLe("AB")), () -> la(CHU_DE).xuatBan(DE),
                () -> la(CHU_DE).goXuong(DE), () -> la(CHU_DE).xoa(DE))) {
            assertThatThrownBy(viec::run).hasFieldOrPropertyWithValue("code", "problem.not_found");
        }
        assertThat(audit).isEmpty();
    }

    @Test
    @DisplayName("★ VD-01 · VD-02 · chưa có bộ test thì không xuất bản được; có rồi thì xuất bản đúng thời điểm của đồng hồ, có audit")
    void vd02_xuat_ban() {
        kho.phienBanBoTest = 0;
        assertThatThrownBy(() -> la(ADMIN).xuatBan(DE))
                .hasFieldOrPropertyWithValue("code", "problem.chua_co_testdata");
        assertThat(kho.daGhi).isEmpty();

        kho.phienBanBoTest = 1;
        la(CHU_DE).xuatBan(DE);

        assertThat(kho.daGhi).containsExactly("PUBLISHED 42 bởi 2 admin=false lúc " + BAY_GIO);
        assertThat(audit).containsExactly("PROBLEM_STATUS_CHANGED problem 42 {status=PUBLISHED}");
    }

    @Test
    @DisplayName("★ XD-02 · XD-03 · đề có bài nộp hoặc thuộc một kỳ thi → không xoá, kể cả ADMIN; có cả hai thì nói về bài nộp trước")
    void xd_khong_duoc_xoa() {
        kho.thuocKyThi = true;
        assertThatThrownBy(() -> la(ADMIN).xoa(DE)).hasFieldOrPropertyWithValue("code", "problem.dang_thuoc_ky_thi");
        kho.coBaiNop = true;
        assertThatThrownBy(() -> la(ADMIN).xoa(DE)).hasFieldOrPropertyWithValue("code", "problem.da_co_bai_nop");

        assertThat(kho.daGhi).isEmpty();
        assertThat(audit).isEmpty();
    }

    @Test
    @DisplayName("★ XD-16 · xoá xong thì audit còn giữ mã và tiêu đề của đề đã mất")
    void xd16_audit_giu_ma_va_tieu_de() {
        la(CHU_DE).xoa(DE);

        assertThat(audit).singleElement().asString().startsWith("PROBLEM_DELETED problem 42")
                .contains("code=DE-42").contains("title=Đề số 42");
    }

    @Test
    @DisplayName("★ SD-10 · audit không chép nội dung đề, ở cả tạo, sửa và xoá")
    void sd10_audit_khong_mang_noi_dung_de() {
        la(CHU_DE).tao(hopLe("AB"));
        la(CHU_DE).sua(DE, hopLe("AB"));
        la(CHU_DE).xoa(DE);

        assertThat(audit).hasSize(3).noneMatch(dong -> dong.contains("Cho $a$") || dong.contains("Nội dung"));
    }
}
