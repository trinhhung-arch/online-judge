package dev.oj.it;

import dev.oj.contests.application.port.ContestAuthoringRepository;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import dev.oj.problems.application.usecase.AuthorProblemUseCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoDeXuongIT extends PostgresIT {

    @Autowired ContestRepository contests;
    @Autowired ContestAuthoringRepository soanKyThi;
    @Autowired SubmitSolutionUseCase submitSolution;
    @Autowired AuthorProblemUseCase authorProblem;

    @Test
    @DisplayName("★ FR-PROB-08 · bảng chưa chốt thì chưa gỡ được đề; gỡ xuống rồi thì đề thôi nhận bài")
    void phai_cho_chot_bang() {
        long id = kyThiDangChay();
        chuaGoDuoc();
        hetGio(id);
        chuaGoDuoc();
        contests.chotBangXepHang(id, Instant.now());
        goXuong();

        khongNhanBai();
    }

    @Test
    @DisplayName("★ FR-PROB-08 · đề đã gỡ được mượn vào kỳ thi → trong giờ thi vẫn nhận bài, hết giờ thì thôi")
    void trong_ky_thi_van_nhan_bai() {
        goXuong();
        long id = kyThiDangChay();

        assertThat(nopBai()).isPositive();

        hetGio(id);
        quenLuotNopVuaRoi(USER_ID);
        khongNhanBai();
    }

    private long kyThiDangChay() {
        Instant bayGio = Instant.now();
        long id = contests.tao(new ContestRepository.ContestMoi("go-de-" + System.nanoTime(),
                "Thi thử", "ICPC", bayGio.minus(Duration.ofHours(2)),
                bayGio.plus(Duration.ofHours(1)), null, 20, false, true, ADMIN_ID));
        soanKyThi.themDe(id, PROBLEM_ID, "A", 100, ADMIN_ID, true);
        return id;
    }

    private void hetGio(long id) {
        jdbc.sql("UPDATE contests SET ends_at = now() - interval '1 minute' WHERE id = :id")
                .param("id", id).update();
    }

    private void goXuong() {
        try (var vai = GiaLapDanhTinh.dongVai(SETTER_ID, "setter", Role.SETTER)) {
            assertThat(vai).isNotNull();
            authorProblem.goXuong(PROBLEM_ID);
        }
    }

    private void chuaGoDuoc() {
        assertThatThrownBy(this::goXuong)
                .hasFieldOrPropertyWithValue("code", "problem.dang_trong_ky_thi");
    }

    private long nopBai() {
        dongVaiNguoiDungDev();   // goXuong đóng vai xong là bỏ vai, không trả lại vai cũ
        return submitSolution.submit(new SubmitSolutionUseCase.Command(
                PROBLEM_ID, "cpp20", "int main(){}")).submissionId();
    }

    private void khongNhanBai() {
        assertThatThrownBy(this::nopBai)
                .hasFieldOrPropertyWithValue("code", "submission.de_da_go_xuong");
    }
}
