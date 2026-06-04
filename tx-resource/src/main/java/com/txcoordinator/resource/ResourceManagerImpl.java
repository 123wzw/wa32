package com.txcoordinator.resource;

import com.txcoordinator.common.enums.ParticipantStatus;
import com.txcoordinator.store.entity.ParticipantLog;
import com.txcoordinator.store.mapper.ParticipantLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class ResourceManagerImpl implements ResourceManager {
    private final ParticipantLogMapper participantLogMapper;

    @Override
    public boolean registerResource(String txId, String serviceName, String url) {
        log.info("Register resource: txId={}, serviceName={}, url={}", txId, serviceName, url);
        return true;
    }

    @Override
    public boolean enlistParticipant(String txId, ParticipantLog participant) {
        try {
            participant.setTxId(txId);
            participant.setCreateTime(LocalDateTime.now());
            participant.setUpdateTime(LocalDateTime.now());
            participantLogMapper.insert(participant);
            log.info("Enlist participant success: txId={}, serviceName={}", txId, participant.getServiceName());
            return true;
        } catch (Exception e) {
            log.error("Enlist participant failed: txId={}", txId, e);
            return false;
        }
    }

    @Override
    public ParticipantStatus getParticipantStatus(Long participantId) {
        ParticipantLog participant = participantLogMapper.selectById(participantId);
        if (participant == null) {
            return null;
        }
        return ParticipantStatus.of(participant.getStatus());
    }
}
