package dev.oj.judging.application.usecase;

import dev.oj.judging.application.port.SubmissionEventBus;
import dev.oj.judging.application.port.SubmissionEventBus.SubmissionEvent;
import dev.oj.judging.application.port.SubmissionEventBus.SubmissionEventListener;
import dev.oj.judging.application.usecase.GetSubmissionUseCase.VisibleSubmission;
import dev.oj.judging.domain.Submission;
import dev.oj.judging.domain.SubmissionStatus;
import dev.oj.platform.security.RequiresRole;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicInteger;

@RequiresRole
@Service
public class WatchSubmissionUseCase {

    private final GetSubmissionUseCase getSubmission;
    private final SubmissionEventBus bus;

    public WatchSubmissionUseCase(GetSubmissionUseCase getSubmission, SubmissionEventBus bus) {
        this.getSubmission = getSubmission;
        this.bus = bus;
    }

    public Watch start(long submissionId, SubmissionEventListener listener) {
        VisibleSubmission authorized = getSubmission.detailById(submissionId);
        if (authorized.submission().status() == SubmissionStatus.DONE) {
            return new Watch(eventOf(authorized.submission()), null);
        }

        AutoCloseable subscription = bus.subscribe(submissionId, withoutOlderAttempts(
                authorized.submission().attempt(),
                authorized.progressVisible() ? listener : withoutProgress(listener)));
        try {
            return new Watch(eventOf(getSubmission.byId(submissionId)), subscription);
        } catch (RuntimeException e) {
            closeQuietly(subscription);
            throw e;
        }
    }

    private static SubmissionEventListener withoutOlderAttempts(int attemptSeen,
                                                                SubmissionEventListener listener) {
        AtomicInteger latest = new AtomicInteger(attemptSeen);
        return event -> {
            if (event.attempt() >= latest.accumulateAndGet(event.attempt(), Math::max)) {
                listener.onEvent(event);
            }
        };
    }

    private static SubmissionEventListener withoutProgress(SubmissionEventListener listener) {
        return event -> {
            if (event.testsDone() == null) {
                listener.onEvent(event);
            }
        };
    }

    private static SubmissionEvent eventOf(Submission submission) {
        return new SubmissionEvent(
                submission.id(),
                submission.attempt(),
                submission.status().name(),
                submission.outcome() == null ? null : submission.outcome().verdict().name(),
                null, null,
                java.time.Instant.now());
    }

    private static void closeQuietly(AutoCloseable subscription) {
        try {
            subscription.close();
        } catch (Exception ignored) {
        }
    }

    public record Watch(SubmissionEvent current, AutoCloseable subscription)
            implements AutoCloseable {

        public boolean alreadyFinished() {
            return subscription == null;
        }

        @Override
        public void close() {
            if (subscription != null) {
                closeQuietly(subscription);
            }
        }
    }
}
