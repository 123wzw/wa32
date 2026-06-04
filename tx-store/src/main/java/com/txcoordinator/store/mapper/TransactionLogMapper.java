package com.txcoordinator.store.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.txcoordinator.store.entity.TransactionLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface TransactionLogMapper extends BaseMapper<TransactionLog> {
    @Select("SELECT * FROM tx_transaction_log WHERE status NOT IN (10, 11, 12) AND expire_time < #{now}")
    List<TransactionLog> findTimeoutTransactions(@Param("now") LocalDateTime now);

    @Select("SELECT * FROM tx_transaction_log WHERE status NOT IN (10, 11, 12) AND retry_count < #{maxRetry} ORDER BY create_time LIMIT #{limit}")
    List<TransactionLog> findPendingTransactions(@Param("maxRetry") int maxRetry, @Param("limit") int limit);
}
