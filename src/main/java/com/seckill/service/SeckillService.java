package com.seckill.service;

import com.seckill.entity.SeckillOrder;

public interface SeckillService {

    /**
     * 秒杀下单
     * @param productId 商品ID
     * @param userId 用户ID
     * @return 订单信息
     */
    SeckillOrder seckill(Long productId, Long userId);

    /**
     * 获取秒杀结果
     * @param productId 商品ID
     * @param userId 用户ID
     * @return 订单ID或状态
     */
    Long getSeckillResult(Long productId, Long userId);
}