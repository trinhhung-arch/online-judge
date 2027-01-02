package dev.oj.problems.infrastructure;

import dev.oj.problems.application.port.TestdataRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcTestdataRepository implements TestdataRepository {

    private static final String SHA_CUA_PHIEN_BAN = """
            SELECT tv.manifest_sha256
              FROM testdata_versions tv
              JOIN problems p ON p.id = tv.problem_id
             WHERE tv.problem_id = :problemId
               AND tv.version = COALESCE(CAST(:version AS integer), p.current_testdata_version)
            """;

    private static final String PHIEN_BAN_KE_TIEP = """
            SELECT COALESCE(max(version), 0) + 1
              FROM testdata_versions
             WHERE problem_id = :problemId
            """;

    private static final String TAO_PHIEN_BAN = """
            INSERT INTO testdata_versions (problem_id, version, manifest_sha256,
                                           test_count, total_bytes, created_by)
            VALUES (:problemId, :version, :manifest, :testCount, :totalBytes, :createdBy)
            ON CONFLICT (problem_id, version) DO UPDATE
               SET manifest_sha256 = EXCLUDED.manifest_sha256,
                   test_count = EXCLUDED.test_count,
                   total_bytes = EXCLUDED.total_bytes
            """;

    private static final String THEM_TESTCASE = """
            INSERT INTO testcases (problem_id, testdata_version, ordinal, is_sample,
                                   input_sha256, output_sha256, input_bytes, output_bytes)
            VALUES (:problemId, :version, :ordinal, :laSample,
                    :inputSha, :outputSha, :inputBytes, :outputBytes)
            ON CONFLICT (problem_id, testdata_version, ordinal) DO UPDATE
               SET is_sample = EXCLUDED.is_sample,
                   input_sha256 = EXCLUDED.input_sha256,
                   output_sha256 = EXCLUDED.output_sha256,
                   input_bytes = EXCLUDED.input_bytes,
                   output_bytes = EXCLUDED.output_bytes
            RETURNING id
            """;

    private static final String THEM_NOI_DUNG_SAMPLE = """
            INSERT INTO sample_testcase_contents (testcase_id, input_text, output_text)
            VALUES (:testcaseId, :input, :output)
            ON CONFLICT (testcase_id) DO UPDATE
               SET input_text = EXCLUDED.input_text,
                   output_text = EXCLUDED.output_text
            """;

    private static final String KICH_HOAT = """
            UPDATE problems SET current_testdata_version = :version WHERE id = :problemId
            """;

    // Không dùng NO KEY: bài đang nộp phải đợi lưu xong (ADR 036 có số đo), nếu không nó lọt vào giữa
    // lúc hỏi "đề có bài nộp chưa" và lúc commit, rồi chấm theo giới hạn cũ mà không ai biết.
    private static final String KHOA_DE = """
            SELECT id FROM problems WHERE id = :problemId FOR UPDATE
            """;

    private static final String SAO_PHIEN_BAN = """
            INSERT INTO testdata_versions (problem_id, version, manifest_sha256,
                                           test_count, total_bytes, created_by, note)
            SELECT v.problem_id,
                   (SELECT max(version) + 1 FROM testdata_versions WHERE problem_id = :problemId),
                   v.manifest_sha256, v.test_count, v.total_bytes, :createdBy,
                   'Vẫn bộ test của phiên bản ' || v.version || ', đổi giới hạn hoặc cách so đáp án'
              FROM testdata_versions v
              JOIN problems p ON p.id = v.problem_id AND p.current_testdata_version = v.version
             WHERE v.problem_id = :problemId
            RETURNING version
            """;

    // shortcut: không sao nhóm test, vì FR-PROB-06 chưa có chỗ nhập nhóm. Làm FR-PROB-06 thì sao cả subtasks.
    private static final String SAO_TESTCASE = """
            INSERT INTO testcases (problem_id, testdata_version, ordinal, is_sample,
                                   input_sha256, output_sha256, input_bytes, output_bytes)
            SELECT t.problem_id, :moi, t.ordinal, t.is_sample,
                   t.input_sha256, t.output_sha256, t.input_bytes, t.output_bytes
              FROM testcases t
              JOIN problems p ON p.id = t.problem_id
                             AND p.current_testdata_version = t.testdata_version
             WHERE t.problem_id = :problemId
            """;

    private static final String SAO_NOI_DUNG_SAMPLE = """
            INSERT INTO sample_testcase_contents (testcase_id, input_text, output_text, explanation)
            SELECT moi.id, c.input_text, c.output_text, c.explanation
              FROM testcases cu
              JOIN problems p ON p.id = cu.problem_id
                             AND p.current_testdata_version = cu.testdata_version
              JOIN sample_testcase_contents c ON c.testcase_id = cu.id
              JOIN testcases moi ON moi.problem_id = cu.problem_id
                                AND moi.testdata_version = :moi
                                AND moi.ordinal = cu.ordinal
             WHERE cu.problem_id = :problemId
            """;

    private final JdbcClient jdbc;

    public JdbcTestdataRepository(@Qualifier("appJdbcClient") JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int phienBanKeTiep(long problemId) {
        // Đợi người đang đổi giới hạn lưu xong: họ cũng lấy số kế tiếp, trùng số là hai bộ test trộn vào nhau.
        khoaDe(problemId);
        return jdbc.sql(PHIEN_BAN_KE_TIEP).param("problemId", problemId)
                .query(Integer.class).single();
    }

    @Override
    public void taoPhienBan(long problemId, int version, String manifestSha256,
                            int testCount, long totalBytes, long createdBy) {
        jdbc.sql(TAO_PHIEN_BAN)
                .param("problemId", problemId)
                .param("version", version)
                .param("manifest", manifestSha256)
                .param("testCount", testCount)
                .param("totalBytes", totalBytes)
                .param("createdBy", createdBy)
                .update();
    }

    @Override
    public long themTestcase(long problemId, int version, int ordinal, boolean laSample,
                             String inputSha256, String outputSha256,
                             int inputBytes, int outputBytes) {
        return jdbc.sql(THEM_TESTCASE)
                .param("problemId", problemId)
                .param("version", version)
                .param("ordinal", ordinal)
                .param("laSample", laSample)
                .param("inputSha", inputSha256)
                .param("outputSha", outputSha256)
                .param("inputBytes", inputBytes)
                .param("outputBytes", outputBytes)
                .query(Long.class)
                .single();
    }

    @Override
    public void themNoiDungSample(long testcaseId, String input, String output) {
        jdbc.sql(THEM_NOI_DUNG_SAMPLE)
                .param("testcaseId", testcaseId)
                .param("input", input)
                .param("output", output)
                .update();
    }

    @Override
    public void kichHoatPhienBan(long problemId, int version) {
        jdbc.sql(KICH_HOAT).param("version", version).param("problemId", problemId).update();
    }

    @Override
    public void khoaDe(long problemId) {
        jdbc.sql(KHOA_DE).param("problemId", problemId).query(Long.class).optional();
    }

    @Override
    public int sangPhienBanMoi(long problemId, long createdBy) {
        int moi = jdbc.sql(SAO_PHIEN_BAN).param("problemId", problemId).param("createdBy", createdBy)
                .query(Integer.class).single();
        jdbc.sql(SAO_TESTCASE).param("problemId", problemId).param("moi", moi).update();
        jdbc.sql(SAO_NOI_DUNG_SAMPLE).param("problemId", problemId).param("moi", moi).update();
        kichHoatPhienBan(problemId, moi);
        return moi;
    }

    @Override
    public java.util.Optional<String> shaCuaPhienBan(long problemId, Integer version) {
        return jdbc.sql(SHA_CUA_PHIEN_BAN)
                .param("problemId", problemId)
                .param("version", version)
                .query(String.class)
                .optional();
    }
}
