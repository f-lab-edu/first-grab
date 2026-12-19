package com.firstgrab.domain.queue.model;

import java.util.List;

import static com.firstgrab.domain.queue.model.QueueState.ADMITTED;
import static com.firstgrab.domain.queue.model.QueueState.NOT_FOUND;
import static com.firstgrab.domain.queue.model.QueueState.WAITING;

public record QueueStatus(QueueState state, Long rank, Long admitUntil) {

    public static QueueStatus admitted(long admitUntil) {
        return new QueueStatus(ADMITTED, null, admitUntil);
    }

    public static QueueStatus waiting(long rank) {
        return new QueueStatus(WAITING, rank, null);
    }

    public static QueueStatus notFound() {
        return new QueueStatus(NOT_FOUND, null, null);
    }

    public static QueueStatus from(List<?> result) {
        if (result == null || result.size() != 2) {
            throw new IllegalStateException("대기열 상태 결과 형식이 올바르지 않습니다. result=" + result);
        }
        long code = toLong(result.get(0));
        long value = toLong(result.get(1));

        if (code == 1L) {
            return admitted(value);
        }
        if(code == 2L) {
            return waiting(value);
        }
        if (code == 0L) {
            return notFound();
        }
        throw new IllegalStateException("알 수 없는 대기열 상태입니다. code=" + code);
    }

    private static long toLong(Object value){
        if(value instanceof Long number) {
            return number;
        }
        throw new IllegalStateException("대기열 상태 값이 숫자가 아닙니다. value=" + value);
    }

}
