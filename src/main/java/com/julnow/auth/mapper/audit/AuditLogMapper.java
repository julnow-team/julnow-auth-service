package com.julnow.auth.mapper.audit;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.julnow.auth.model.audit.AuditAction;
import com.julnow.auth.model.audit.AuditTargetType;

// SQL is in resources/mybatis/audit/AuditLogMapper.xml. Insert only, the history never changes
@Mapper
public interface AuditLogMapper {

    void insert(@Param("adminId") Long adminId, @Param("action") AuditAction action,
                @Param("targetType") AuditTargetType targetType, @Param("targetId") Long targetId,
                @Param("detail") String detail);
}
