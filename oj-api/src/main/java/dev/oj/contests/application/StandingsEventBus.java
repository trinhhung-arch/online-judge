package dev.oj.contests.application;

public interface StandingsEventBus {

    void bangDaDoi(long contestId);

    /** Trả null khi chưa nghe được: Redis không trả lời. */
    AutoCloseable subscribe(long contestId, Runnable khiDoi);
}
