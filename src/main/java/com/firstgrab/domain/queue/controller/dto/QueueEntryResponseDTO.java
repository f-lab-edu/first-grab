package com.firstgrab.domain.queue.controller.dto;

import com.firstgrab.domain.queue.model.QueueState;
import com.firstgrab.domain.queue.service.dto.QueueEntryResult;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class QueueEntryResponseDTO {

    private final QueueState status;
    private final Long position;
    private final Integer pollIntervalSeconds;
    private final Long admitRemainingSeconds;

    public static QueueEntryResponseDTO from(QueueEntryResult result) {
        return new QueueEntryResponseDTO(result.getStatus(), result.getPosition(),
                result.getPollIntervalSeconds(), result.getAdmitRemainingSeconds());
    }
}
