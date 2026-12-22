package dev.oj.judging.api;

import dev.oj.judging.application.usecase.WatchSubmissionUseCase;
import dev.oj.platform.web.SseEmitters;
import dev.oj.platform.web.SseStreams;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/submissions")
public class SubmissionSseController {

    private final WatchSubmissionUseCase watchSubmission;
    private final SseStreams streams;

    public SubmissionSseController(WatchSubmissionUseCase watchSubmission, SseStreams streams) {
        this.watchSubmission = watchSubmission;
        this.streams = streams;
    }

    @GetMapping(value = "/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable long id) {
        return streams.mo(emitter -> {
            WatchSubmissionUseCase.Watch watch = watchSubmission.start(id, event -> {
                SseEmitters.send(emitter, event);
                if (event.isTerminal()) {
                    emitter.complete();
                }
            });
            SseEmitters.send(emitter, watch.current());
            return watch.alreadyFinished() ? null : watch;
        });
    }
}
