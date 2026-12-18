package com.firstgrab.domain.queue.service.dto;

import com.firstgrab.domain.queue.model.QueueState;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class QueueEntryResult {

    private final QueueState status;
    private final Long position;
    private final Integer pollIntervalSeconds;
    private final Long admitRemainingSeconds;

    public static QueueEntryResult waiting(long position, int pollIntervalSeconds) {
        return new QueueEntryResult(QueueState.WAITING, position, pollIntervalSeconds, null);
    }

    public static QueueEntryResult admitted(long admitRemainingSeconds) {
        return new QueueEntryResult(QueueState.ADMITTED, null, null, admitRemainingSeconds);
    }
}
