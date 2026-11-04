package com.ecommerce.mapper;

import lombok.Data;
import org.apache.ibatis.annotations.*;

/** 请求占位与订单落库处于同一事务，重复请求等待原事务并复用结果。 */
public interface CheckoutRequestMapper {
    @Insert("INSERT INTO checkout_request(user_id, request_id, request_hash) VALUES(#{userId}, #{requestId}, #{hash}) "
            + "ON DUPLICATE KEY UPDATE user_id=VALUES(user_id)")
    int reserve(@Param("userId") Long userId, @Param("requestId") String requestId, @Param("hash") String hash);

    @Select("SELECT request_hash, order_id FROM checkout_request WHERE user_id=#{userId} AND request_id=#{requestId} FOR UPDATE")
    CheckoutRequest lock(@Param("userId") Long userId, @Param("requestId") String requestId);

    @Update("UPDATE checkout_request SET order_id=#{orderId} WHERE user_id=#{userId} AND request_id=#{requestId}")
    int complete(@Param("userId") Long userId, @Param("requestId") String requestId, @Param("orderId") Long orderId);

    @Data
    class CheckoutRequest {
        private String requestHash;
        private Long orderId;
    }
}
