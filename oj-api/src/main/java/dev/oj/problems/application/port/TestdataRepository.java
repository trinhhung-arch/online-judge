package dev.oj.problems.application.port;

public interface TestdataRepository {

    int phienBanKeTiep(long problemId);

    void taoPhienBan(long problemId, int version, String manifestSha256,
                     int testCount, long totalBytes, long createdBy);

    long themTestcase(long problemId, int version, int ordinal, boolean laSample,
                      String inputSha256, String outputSha256, int inputBytes, int outputBytes);

    void themNoiDungSample(long testcaseId, String input, String output);

    void kichHoatPhienBan(long problemId, int version);

    /** Giữ dòng đề tới hết transaction, để hai lượt sửa cùng lúc xếp hàng sau nhau. */
    void khoaDe(long problemId);

    /** Đưa đề sang một phiên bản mới mang đúng bộ test đang dùng. Trả về số phiên bản mới. */
    int sangPhienBanMoi(long problemId, long createdBy);

    java.util.Optional<String> shaCuaPhienBan(long problemId, Integer version);
}
