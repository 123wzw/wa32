package com.txcoordinator.store.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.txcoordinator.store.entity.ParticipantLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ParticipantLogMapper extends BaseMapper<ParticipantLog> {
    @Select("SELECT * FROM tx_participant_log WHERE tx_id = #{txId} ORDER BY order_num")
    List<ParticipantLog> findByTxId(@Param("txId") String txId);

    @Select("SELECT * FROM tx_participant_log WHERE status IN (4, 6, 9) AND next_retry_time <= #{now} AND retry_count < 3 ORDER BY next_retry_time LIMIT 100")
    List<ParticipantLog> findPendingRetryParticipants(@Param("now") LocalDateTime now);
}
