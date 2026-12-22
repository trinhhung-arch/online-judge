package dev.oj.platform.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.oj.contract.JudgeEndpoints;
import dev.oj.platform.error.ApiError;
import dev.oj.platform.security.AuthorizationException;
import dev.oj.platform.security.CurrentUserProvider;
import dev.oj.platform.trace.TraceIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;

public class GioiHanThanRequestFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(GioiHanThanRequestFilter.class);

    public static final String MA_LOI = "request.body_too_large";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final long tran;
    private final CurrentUserProvider currentUser;

    public GioiHanThanRequestFilter(DataSize tran, CurrentUserProvider currentUser) {
        if (tran == null || tran.toBytes() <= 0) {
            throw new IllegalStateException("oj.request-body-max phải dương: " + tran);
        }
        this.tran = tran.toBytes();
        this.currentUser = currentUser;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getServletPath().startsWith(JudgeEndpoints.BASE + "/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        boolean multipart = StringUtils.startsWithIgnoreCase(request.getContentType(), "multipart/");
        long doDai = request.getContentLengthLong();
        if (doDai <= tran && !(multipart && doDai < 0)) {
            chain.doFilter(new DemThan(request, tran), response);
            return;
        }
        boolean duocSoanDe;
        try {
            duocSoanDe = multipart && currentUser.current().role().canAuthorProblems();
        } catch (AuthorizationException e) {
            tuChoi(request, response, HttpStatus.UNAUTHORIZED,
                    ApiError.of(e.code(), e.publicMessage(), TraceIdFilter.current()));
            return;
        }
        if (duocSoanDe) {
            chain.doFilter(request, response);
        } else {
            tuChoi(request, response, HttpStatus.CONTENT_TOO_LARGE, loi(tran));
        }
    }

    private void tuChoi(HttpServletRequest request, HttpServletResponse response,
                        HttpStatus ma, ApiError loi) throws IOException {
        log.warn("[{}] {} — {} {} vượt {} byte", loi.code(), ma.value(), request.getMethod(),
                request.getRequestURI(), tran);
        response.setStatus(ma.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        JSON.writeValue(response.getWriter(), loi);
    }

    public static ApiError loi(long tran) {
        return new ApiError(MA_LOI, "Nội dung gửi lên quá lớn.", TraceIdFilter.current(),
                Map.of("maxBytes", tran));
    }

    public static final class ThanQuaLon extends IOException {

        private final long tran;

        ThanQuaLon(long tran) {
            super("thân request vượt " + tran + " byte");
            this.tran = tran;
        }

        public long tran() {
            return tran;
        }
    }

    private static final class DemThan extends HttpServletRequestWrapper {

        private final long tran;
        private ServletInputStream boc;

        DemThan(HttpServletRequest request, long tran) {
            super(request);
            this.tran = tran;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (boc == null) {
                boc = new DemLuong(super.getInputStream());
            }
            return boc;
        }

        private final class DemLuong extends ServletInputStream {

            private final ServletInputStream goc;
            private long daDoc;

            DemLuong(ServletInputStream goc) {
                this.goc = goc;
            }

            @Override
            public int read() throws IOException {
                int b = goc.read();
                if (b >= 0) {
                    dem(1);
                }
                return b;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                int n = goc.read(b, off, len);
                if (n > 0) {
                    dem(n);
                }
                return n;
            }

            private void dem(int n) throws IOException {
                daDoc += n;
                if (daDoc > tran) {
                    throw new ThanQuaLon(tran);
                }
            }

            @Override
            public boolean isFinished() {
                return goc.isFinished();
            }

            @Override
            public boolean isReady() {
                return goc.isReady();
            }

            @Override
            public void setReadListener(ReadListener listener) {
                goc.setReadListener(listener);
            }
        }
    }

    @Configuration
    public static class Registration {

        @Bean
        public FilterRegistrationBean<GioiHanThanRequestFilter> gioiHanThanRequestFilter(
                @Value("${oj.request-body-max}") DataSize tran, CurrentUserProvider currentUser) {
            var registration = new FilterRegistrationBean<>(
                    new GioiHanThanRequestFilter(tran, currentUser));
            registration.addUrlPatterns("/*");
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
            registration.setName("gioiHanThanRequestFilter");
            return registration;
        }
    }
}
