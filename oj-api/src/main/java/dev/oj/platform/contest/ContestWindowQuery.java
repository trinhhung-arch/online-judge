package dev.oj.platform.contest;

import java.util.List;
import java.util.OptionalLong;

public interface ContestWindowQuery {

    OptionalLong contestDangChayChuaDe(long problemId);

    boolean deThuocKyThiChuaChot(long problemId);

    boolean coKyThiDangChay();

    boolean deBiKhoaBoiLichThi(long problemId, Long userId, boolean laNguoiRaDe);

    List<Long> deBiKhoaChoNguoiXem(Long userId);

    boolean deNamTrongKyThiNaoDo(long problemId);
}
