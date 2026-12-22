package dev.oj.platform.web;

import dev.oj.platform.error.DomainException;

public class TooManyStreamsException extends DomainException {

    public TooManyStreamsException(int tran) {
        super(Kind.RATE_LIMITED, "sse.qua_nhieu_luong",
                "Bạn đang mở quá nhiều trang theo dõi trực tiếp (tối đa " + tran
                        + "). Đóng bớt rồi tải lại trang.",
                "Chạm oj.sse.max-per-user");
    }
}
