package com.seckill.controller;

import com.seckill.entity.SeckillOrder;
import com.seckill.service.SeckillService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/seckill")
@RequiredArgsConstructor
public class SeckillController {

    private final SeckillService seckillService;

    /**
     * 秒杀接口
     * @param productId 商品ID
     * @param userId 用户ID
     * @return 订单信息
     */
    @PostMapping("/{productId}")
    public SeckillOrder seckill(@PathVariable Long productId, @RequestParam Long userId) {
        log.info("用户{}开始秒杀商品{}", userId, productId);
        return seckillService.seckill(productId, userId);
    }

    /**
     * 查询秒杀结果
     * @param productId 商品ID
     * @param userId 用户ID
     * @return 订单ID
     */
    @GetMapping("/result/{productId}")
    public Long getResult(@PathVariable Long productId, @RequestParam Long userId) {
        return seckillService.getSeckillResult(productId, userId);
    }
}