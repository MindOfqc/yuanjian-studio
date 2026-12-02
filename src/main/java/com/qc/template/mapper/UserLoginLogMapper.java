package com.qc.template.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

public interface UserLoginLogMapper {

    @Insert("INSERT INTO user_login_log (userId, ipAddress, userAgent) VALUES (#{userId}, #{ipAddress}, #{userAgent})")
    void insertLogin(@Param("userId") long userId, @Param("ipAddress") String ipAddress,
                     @Param("userAgent") String userAgent);
}
