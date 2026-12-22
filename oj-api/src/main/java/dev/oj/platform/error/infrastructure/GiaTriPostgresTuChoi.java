package dev.oj.platform.error.infrastructure;

import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;

public final class GiaTriPostgresTuChoi {

    private static final Map<String, String> LY_DO_THEO_SQLSTATE = Map.of(
            "22021", "ký tự không lưu được",
            "22P05", "ký tự không lưu được trong JSON",
            "22003", "số ngoài khoảng",
            "22008", "thời điểm ngoài khoảng");

    private GiaTriPostgresTuChoi() {
    }

    public static Optional<String> lyDo(DataIntegrityViolationException e) {
        return e.getMostSpecificCause() instanceof SQLException sql && sql.getSQLState() != null
                ? Optional.ofNullable(LY_DO_THEO_SQLSTATE.get(sql.getSQLState()))
                : Optional.empty();
    }
}
