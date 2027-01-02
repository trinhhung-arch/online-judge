package dev.oj.platform.error;

import dev.oj.platform.trace.TraceIdFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.lang.reflect.Method;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("★ handler cho client ngắt kết nối trả về void — không cố ghi thân response")
    void handler_ngat_ket_noi_khong_tra_than() throws NoSuchMethodException {
        Method m = GlobalExceptionHandler.class
                .getMethod("handleClientDaNgatKetNoi", AsyncRequestNotUsableException.class);

        assertThat(m.getReturnType())
                .as("phải là void: client đã đi rồi, không có ai nhận thân response")
                .isEqualTo(void.class);

        assertThat(m.getAnnotation(ExceptionHandler.class).value())
                .containsExactly(AsyncRequestNotUsableException.class);
    }

    @Test
    @DisplayName("nuốt gọn, không ném tiếp")
    void khong_nem_tiep() {
        assertThatCode(() -> handler.handleClientDaNgatKetNoi(
                new AsyncRequestNotUsableException("client đã đóng")))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ lỗi 4xx của Spring giữ đúng mã và header — 500 giả làm người trực đi tìm một sự cố không có")
    void loi_cua_nguoi_goi_giu_dung_ma() {
        var saiPhuongThuc = handler.handleUnexpected(
                new HttpRequestMethodNotSupportedException("PUT", List.of("GET")));

        assertThat(saiPhuongThuc.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(saiPhuongThuc.getHeaders().getAllow()).containsExactly(HttpMethod.GET);
        assertThat(saiPhuongThuc.getBody()).extracting("code").isEqualTo("request.rejected");
        assertThat(handler.handleUnexpected(new HttpMediaTypeNotSupportedException("xml"))
                .getStatusCode()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(handler.handleTepQuaLon(new MaxUploadSizeExceededException(-1))
                .getStatusCode()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
    }

    @Test
    @DisplayName("★ NH-13 · Retry-After làm tròn LÊN, ít nhất 1 giây — làm tròn xuống thì khách quay lại đúng hẹn vẫn bị 429")
    void retry_after_lam_tron_len() {
        Map<Duration, Long> kyVong = Map.of(
                Duration.ofMillis(9_200), 10L,
                Duration.ofSeconds(9).plusNanos(1), 10L,
                Duration.ofSeconds(10), 10L,
                Duration.ofMillis(300), 1L,
                Duration.ZERO, 1L);

        kyVong.forEach((conLai, giay) -> {
            var res = handler.handleDomain(new DomainException(DomainException.Kind.RATE_LIMITED,
                    "ma.gia", "câu giả", "log giả", conLai, null) {
            });
            assertThat(res.getHeaders().getFirst(HttpHeaders.RETRY_AFTER))
                    .as("còn %s", conLai).isEqualTo(String.valueOf(giay));
            assertThat(res.getBody().details()).as("thân và header nói cùng một con số")
                    .containsEntry("retryAfterSeconds", giay);
        });
    }

    @Test
    @DisplayName("★ Postgres từ chối GIÁ TRỊ người gọi gửi → 400; lỗi dữ liệu khác vẫn là 500 để không che lỗi của ta")
    void gia_tri_postgres_tu_choi() {
        for (String sqlState : List.of("22021", "22P05", "22003", "22008")) {
            var res = handler.handleGiaTriPostgresTuChoi(loiSql(sqlState));
            assertThat(res.getStatusCode()).as(sqlState).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(res.getBody()).extracting("code").isEqualTo("request.invalid");
        }
        for (String sqlState : new String[]{"22012", "23503", "23514", null}) {
            assertThat(handler.handleGiaTriPostgresTuChoi(loiSql(sqlState)).getStatusCode())
                    .as("%s", sqlState).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        }
        assertThat(handler.handleGiaTriPostgresTuChoi(new DataIntegrityViolationException("không có gốc"))
                .getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    @DisplayName("★ NT-24, NT-25 · câu báo lỗi 500 mang sẵn mã sự cố, và không hứa gì về bài nộp")
    void cau_bao_500() {
        TraceIdFilter.set("5bb1d25c553d9e9e");
        try {
            var than = handler.handleUnexpected(new IllegalStateException("kho dữ liệu không trả lời")).getBody();

            assertThat(than.message()).contains("5bb1d25c553d9e9e").doesNotContain("không bị ảnh hưởng");
            assertThat(than.traceId()).isEqualTo("5bb1d25c553d9e9e");
        } finally {
            TraceIdFilter.clear();
        }
    }

    private static DataIntegrityViolationException loiSql(String sqlState) {
        return new DataIntegrityViolationException("gói", new SQLException("gốc", sqlState));
    }

    @Test
    @DisplayName("lưới cuối vẫn còn nguyên, và vẫn trả 500 kèm traceId")
    void luoi_cuoi_van_con() {
        boolean coLuoiCuoi = Arrays.stream(GlobalExceptionHandler.class.getMethods())
                .map(m -> m.getAnnotation(ExceptionHandler.class))
                .filter(a -> a != null)
                .anyMatch(a -> Arrays.asList(a.value()).contains(Exception.class));

        assertThat(coLuoiCuoi)
                .as("xoá lưới cuối là để mọi lỗi chưa lường trước lọt ra ngoài dưới dạng "
                        + "trang lỗi mặc định của Tomcat, kèm chi tiết nội bộ")
                .isTrue();

        assertThat(handler.handleUnexpected(new IllegalStateException("hỏng thật"))
                .getStatusCode().value())
                .isEqualTo(500);
    }
}
