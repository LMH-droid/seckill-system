package com.seckill.service;

import com.seckill.entity.SeckillOrder;

/**
 * Kafka 异步订单处理器
 * 用于流量削峰：秒杀请求先写入 Kafka，异步消费落库
 */
public interface KafkaOrderProcessor {
    /**
     * 发送秒杀订单消息到 Kafka
     */
    void sendSeckillMessage(Long productId, Long userId);

    /**
     * 消费秒杀订单消息（异步落库）
     */
    void processSeckillMessage(String message);
}
