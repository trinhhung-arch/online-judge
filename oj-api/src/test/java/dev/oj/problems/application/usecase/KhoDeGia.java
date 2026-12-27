package dev.oj.problems.application.usecase;

import dev.oj.contract.CheckerType;
import dev.oj.contract.ScoringMode;
import dev.oj.platform.contest.ContestWindowQuery;
import dev.oj.problems.application.port.ProblemAuthoringRepository;
import dev.oj.problems.domain.FeedbackLevel;
import dev.oj.problems.domain.Problem;
import dev.oj.problems.domain.ProblemStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

final class KhoDeGia implements ProblemAuthoringRepository, ContestWindowQuery {

    static final long DE = 42L;
    static final long CHU = 2L;

    final List<String> daGhi = new ArrayList<>();
    NewProblem deMoi;
    ProblemEdit banSua;
    int phienBanBoTest = 1;
    boolean coBaiNop;
    boolean thuocKyThi;
    boolean kyThiChuaChot;
    boolean bienMatLucGhi;
    List<Long> idBiKhoa = List.of();

    @Override
    public Optional<Problem> findForAuthorById(long id, long requesterId, boolean laAdmin) {
        if (id != DE || !(laAdmin || requesterId == CHU)) {
            return Optional.empty();
        }
        return Optional.of(new Problem(DE, "DE-42", "Đề số 42", "Nội dung", 1000, 262_144, 65_536,
                CheckerType.TOKEN, null, ScoringMode.ALL_OR_NOTHING, FeedbackLevel.TEST_INDEX,
                ProblemStatus.DRAFT, phienBanBoTest, CHU, false));
    }

    @Override
    public long taoMoi(NewProblem problem) {
        deMoi = problem;
        daGhi.add("tạo " + problem.code());
        return DE;
    }

    @Override
    public boolean capNhat(long id, ProblemEdit sua, long requesterId, boolean laAdmin) {
        banSua = sua;
        return ghi("sửa " + id + " bởi " + requesterId + " admin=" + laAdmin);
    }

    @Override
    public boolean doiTrangThai(long id, ProblemStatus moi, long requesterId, boolean laAdmin, Instant luc) {
        return ghi(moi + " " + id + " bởi " + requesterId + " admin=" + laAdmin + " lúc " + luc);
    }

    @Override
    public boolean xoa(long id, long requesterId, boolean laAdmin) {
        return ghi("xoá " + id + " bởi " + requesterId + " admin=" + laAdmin);
    }

    private boolean ghi(String viec) {
        if (!bienMatLucGhi) {
            daGhi.add(viec);
        }
        return !bienMatLucGhi;
    }

    @Override
    public boolean coBaiNop(long problemId) {
        return coBaiNop;
    }

    @Override
    public boolean deNamTrongKyThiNaoDo(long problemId) {
        return thuocKyThi;
    }

    @Override
    public boolean deThuocKyThiChuaChot(long problemId) {
        return kyThiChuaChot;
    }

    @Override
    public Optional<Problem> findForAuthor(String code, long requesterId, boolean laAdmin) {
        throw new UnsupportedOperationException();
    }

    @Override
    public OptionalLong contestDangChayChuaDe(long problemId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean coKyThiDangChay() {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean deBiKhoaBoiLichThi(long problemId, Long userId, boolean laNguoiRaDe) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<Long> deBiKhoaChoNguoiXem(Long userId) {
        return idBiKhoa;
    }
}
