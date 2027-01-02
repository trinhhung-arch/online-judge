package dev.oj.platform.security;

import dev.oj.contests.api.ContestController;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.usecase.GetContestUseCase;
import dev.oj.contests.application.usecase.GetStandingsUseCase;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.ContestFormats;
import dev.oj.contract.CheckerType;
import dev.oj.contract.ScoringMode;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.config.AppPropertiesGia;
import dev.oj.platform.contest.ContestWindowQuery;
import dev.oj.platform.error.GlobalExceptionHandler;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.web.CursorPage;
import dev.oj.problems.api.ProblemController;
import dev.oj.problems.application.StatementService;
import dev.oj.problems.application.port.ProblemRepository;
import dev.oj.problems.application.usecase.GetProblemUseCase;
import dev.oj.problems.application.usecase.ListProblemsUseCase;
import dev.oj.problems.domain.FeedbackLevel;
import dev.oj.problems.domain.Problem;
import dev.oj.problems.domain.ProblemStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Kỳ thi số 5 đang chạy, phải đăng ký mới mở được đề số 42, và chỉ người số 7 đã đăng ký. */
class TokenQuaHanTrangCongKhaiTest {

    private static final String KY_THI = "/api/v1/contests/k1";
    private static final String BANG = "/api/v1/contests/5/standings";
    private static final String DE = "/api/v1/problems/A-PLUS-B";
    private static final String DS_DE = "/api/v1/problems";

    private final AppProperties app = AppPropertiesGia.macDinh();
    private MockMvc may;

    @BeforeEach
    void dung_may() {
        var nguoiGoi = new JwtCurrentUserProvider(mock());

        ProblemRepository kho = mock();
        when(kho.findPublishedByCode("A-PLUS-B")).thenReturn(Optional.of(new Problem(42L, "A-PLUS-B",
                "A + B", "x", 1000, 262_144, 65_536, CheckerType.TOKEN, null,
                ScoringMode.ALL_OR_NOTHING, FeedbackLevel.TEST_INDEX, ProblemStatus.PUBLISHED, 5, 1L,
                false)));
        when(kho.danhSachDaXuatBan(any(), any(), anyInt())).thenReturn(new CursorPage<>(List.of(), null));
        ContestWindowQuery lich = mock();
        when(lich.deBiKhoaBoiLichThi(eq(42L), any(), eq(false)))
                .thenAnswer(g -> !Long.valueOf(7L).equals(g.getArgument(1)));
        StatementService loi = mock();
        when(loi.html(anyString(), anyString())).thenReturn("<p>x</p>");

        Instant batDau = Instant.now().minus(Duration.ofMinutes(20));
        Contest kyThi = new Contest(5L, "k1", "Thi thử", ContestFormats.tuMa("ICPC"), batDau,
                batDau.plus(Duration.ofHours(3)), null, null, 20, true, true, 1L);
        ContestRepository cacKyThi = mock();
        when(cacKyThi.timTheoSlug("k1")).thenReturn(Optional.of(kyThi));
        when(cacKyThi.timTheoId(5L)).thenReturn(Optional.of(kyThi));
        when(cacKyThi.daDangKy(5L, 7L)).thenReturn(true);

        Clock gio = Clock.systemUTC();
        may = MockMvcBuilders.standaloneSetup(
                        new ProblemController(new GetProblemUseCase(kho, loi, lich, nguoiGoi),
                                new ListProblemsUseCase(nguoiGoi, kho, lich), app),
                        new ContestController(new GetContestUseCase(nguoiGoi, cacKyThi, gio), null,
                                new GetStandingsUseCase(nguoiGoi, cacKyThi, mock(), app, gio),
                                null, null, null, null))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new JwtAuthFilter(new JwtService(app, gio)))
                .build();
    }

    private String token(Duration tuoi) {
        return "Bearer " + new JwtService(app, Clock.offset(Clock.systemUTC(), tuoi.negated()))
                .phat(new CurrentUser(7L, "an", Role.USER));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {KY_THI, BANG, DE, DS_DE, DS_DE + "?daGiai=true"})
    @DisplayName("★ DD-21, VP-23 · token quá 15 phút ở trang công khai → 401 đúng mã để trang đổi phiên rồi hỏi lại, không trả lời như với khách")
    void token_qua_han_khong_bi_coi_la_khach(String duong) throws Exception {
        may.perform(get(duong).header("Authorization", token(Duration.ofMinutes(16))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.token_het_han"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {KY_THI, BANG, DS_DE})
    @DisplayName("DD-21 · khách và token rác vẫn xem được trang công khai")
    void khach_va_token_rac_van_xem_duoc(String duong) throws Exception {
        may.perform(get(duong)).andExpect(status().isOk());
        may.perform(get(duong).header("Authorization", "Bearer rac")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("★ DD-21 · đề đang khoá: người đã đăng ký còn phiên thì mở được, khách thì không")
    void de_dang_khoa_chi_mo_cho_nguoi_da_dang_ky() throws Exception {
        may.perform(get(DE).header("Authorization", token(Duration.ZERO))).andExpect(status().isOk());
        may.perform(get(DE)).andExpect(status().isNotFound());
        may.perform(get(KY_THI).header("Authorization", token(Duration.ZERO)))
                .andExpect(jsonPath("$.daDangKy").value(true));
        may.perform(get(KY_THI)).andExpect(jsonPath("$.daDangKy").value(false));
    }
}
