package com.txcoordinator.store.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.txcoordinator.store.entity.IdempotentRecord;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface IdempotentRecordMapper extends BaseMapper<IdempotentRecord> {
}
