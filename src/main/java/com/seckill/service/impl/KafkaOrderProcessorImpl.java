package com.seckill.service.impl;

import com.seckill.entity.SeckillOrder;
import com.seckill.mapper.SeckillOrderMapper;
import com.seckill.service.KafkaOrderProcessor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class KafkaOrderProcessorImpl implements KafkaOrderProcessor {

    private static final String TOPIC = "seckill-orders";

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final SeckillOrderMapper orderMapper;

    @Override
    public void sendSeckillMessage(Long productId, Long userId) {
        String message = productId + ":" + userId;
        kafkaTemplate.send(TOPIC, userId.toString(), message);
        log.debug("秒杀消息已发送到Kafka: product={}, user={}", productId, userId);
    }

    @Override
    // @KafkaListener(topics = TOPIC, concurrency = "3")  // Kafka未启动时注释掉
    public void processSeckillMessage(String message) {
        try {
            String[] parts = message.split(":");
            Long productId = Long.parseLong(parts[0]);
            Long userId = Long.parseLong(parts[1]);
            log.info("Kafka消费秒杀消息: product={}, user={}", productId, userId);
        } catch (Exception e) {
            log.error("Kafka消费秒杀消息异常: {}", message, e);
        }
    }
}
