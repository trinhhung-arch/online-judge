package dev.oj.contests.api;

import dev.oj.contests.application.StandingsEventBus;
import dev.oj.contests.application.usecase.GetStandingsUseCase;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.web.SseEmitters;
import dev.oj.platform.web.SseStreams;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

@RestController
@RequestMapping("/api/v1/contests")
public class StandingsSseController {

    private final GetStandingsUseCase getStandings;
    private final StandingsEventBus bus;
    private final SseStreams streams;

    public StandingsSseController(GetStandingsUseCase getStandings, StandingsEventBus bus,
                                  SseStreams streams) {
        this.getStandings = getStandings;
        this.bus = bus;
        this.streams = streams;
    }

    @GetMapping(value = "/{contestId}/standings/stream",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable long contestId) {
        return streams.mo(emitter -> {
            CurrentUser nguoiGoi = getStandings.nguoiGoiHienTai();
            Lock tungLuot = new ReentrantLock();
            Runnable guiBang = () -> {
                tungLuot.lock();
                try {
                    SseEmitters.send(emitter, ContestResponses.BangXepHang.tu(
                            getStandings.thucHien(contestId, nguoiGoi)));
                } finally {
                    tungLuot.unlock();
                }
            };
            AutoCloseable dangNghe = bus.subscribe(contestId, guiBang);
            if (dangNghe == null) {
                return null;
            }
            try {
                guiBang.run();
            } catch (RuntimeException e) {
                SseStreams.dongIm(dangNghe);
                throw e;
            }
            return dangNghe;
        });
    }
}
