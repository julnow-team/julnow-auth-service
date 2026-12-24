package com.julnow.auth.mapper.outbox;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.julnow.auth.model.outbox.OutboxEmail;

// SQL is in resources/mybatis/outbox/OutboxMapper.xml
@Mapper
public interface OutboxMapper {

    // Newest first
    List<OutboxEmail> findAll(@Param("limit") int limit, @Param("offset") long offset);

    long countAll();

    // Sets id from the database
    void insert(OutboxEmail email);
}
