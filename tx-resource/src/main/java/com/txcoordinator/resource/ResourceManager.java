package com.txcoordinator.resource;

import com.txcoordinator.common.enums.ParticipantStatus;
import com.txcoordinator.store.entity.ParticipantLog;

public interface ResourceManager {
    boolean registerResource(String txId, String serviceName, String url);

    boolean enlistParticipant(String txId, ParticipantLog participant);

    ParticipantStatus getParticipantStatus(Long participantId);
}
