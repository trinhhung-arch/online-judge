package dev.oj.problems.api;

import dev.oj.contract.CheckerType;
import dev.oj.contract.ScoringMode;
import dev.oj.problems.application.usecase.AuthorProblemUseCase;
import dev.oj.problems.domain.FeedbackLevel;
import dev.oj.problems.domain.ProblemsException;

import java.math.BigDecimal;
import java.util.function.Function;

public record ProblemAuthoringRequest(
        String code,
        String title,
        String statementMd,
        Integer timeLimitMs,
        Integer memoryLimitKb,
        String checkerType,
        BigDecimal checkerEpsilon,
        String scoringMode,
        String feedbackLevel,
        Boolean allowPublicSolutions,
        String revision) {

    public AuthorProblemUseCase.Command toCommand() {
        return new AuthorProblemUseCase.Command(
                code, title, statementMd,
                timeLimitMs == null ? 1000 : timeLimitMs,
                memoryLimitKb == null ? 262_144 : memoryLimitKb,
                luaChon("checkerType", checkerType, CheckerType.TOKEN, CheckerType::fromCode),
                checkerEpsilon,
                luaChon("scoringMode", scoringMode, ScoringMode.ALL_OR_NOTHING, ScoringMode::valueOf),
                luaChon("feedbackLevel", feedbackLevel, FeedbackLevel.TEST_INDEX,
                        FeedbackLevel::valueOf),
                Boolean.TRUE.equals(allowPublicSolutions));
    }

    private static <T> T luaChon(String truong, String giaTri, T macDinh, Function<String, T> doi) {
        if (giaTri == null) {
            return macDinh;
        }
        try {
            return doi.apply(giaTri);
        } catch (IllegalArgumentException e) {
            throw ProblemsException.khongHopLe("problem.lua_chon_khong_hop_le",
                    "Giá trị của " + truong + " không có trong danh sách cho phép.");
        }
    }
}
