package com.seckill.service.impl;

import com.alibaba.csp.sentinel.annotation.SentinelResource;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.seckill.entity.SeckillOrder;
import com.seckill.entity.SeckillProduct;
import com.seckill.mapper.SeckillOrderMapper;
import com.seckill.mapper.SeckillProductMapper;
import com.seckill.service.BloomFilterService;
import com.seckill.service.KafkaOrderProcessor;
import com.seckill.service.SeckillService;
import com.seckill.service.StockCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class SeckillServiceImpl implements SeckillService {

    private final SeckillProductMapper productMapper;
    private final SeckillOrderMapper orderMapper;
    private final StockCacheService stockCacheService;
    private final RedisTemplate<String, Object> redisTemplate;
    private final DefaultRedisScript<Long> deductStockScript;
    private final BloomFilterService bloomFilterService;

    @Qualifier("productCache")
    private final Cache<Long, Object> productCache;
    @Qualifier("stockCache")
    private final Cache<String, Integer> stockCache;

    private static final String STOCK_KEY_PREFIX = "seckill:stock:";
    private static final String USER_SET_PREFIX = "seckill:users:";
    private static final String ORDER_KEY_PREFIX = "seckill:order:";

    @Override
    @SentinelResource(value = "seckill", blockHandler = "seckillBlockHandler")
    public SeckillOrder seckill(Long productId, Long userId) {
        // 1. 布隆过滤器拦截非法商品ID（解决缓存穿透）
        if (!bloomFilterService.mightContain(String.valueOf(productId))) {
            throw new RuntimeException("商品不存在");
        }

        // 2. 参数校验
        if (productId == null || userId == null) {
            throw new IllegalArgumentException("参数不能为空");
        }

        // 3. 从Caffeine本地缓存获取商品信息（L1缓存，快于Redis）
        String productKey = "seckill:product:" + productId;
        SeckillProduct product = (SeckillProduct) productCache.get(productId, k -> {
            Object cached = redisTemplate.opsForValue().get(productKey);
            return cached;
        });
        if (product == null) {
            // Redis也没有，查数据库
            product = productMapper.selectById(productId);
            if (product == null) {
                throw new RuntimeException("商品不存在");
            }
            redisTemplate.opsForValue().set(productKey, product, 24, TimeUnit.HOURS);
        }

        // 4. 校验秒杀时间
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(product.getStartTime()) || now.isAfter(product.getEndTime())) {
            throw new RuntimeException("不在秒杀时间内");
        }

        // 5. 执行Lua脚本扣减库存（原子操作）
        String stockKey = STOCK_KEY_PREFIX + productId;
        String userKey = USER_SET_PREFIX + productId;

        Long result = redisTemplate.execute(deductStockScript,
                Arrays.asList(stockKey, userKey),
                userId.toString(), "1");

        if (result == null) throw new RuntimeException("系统繁忙，请重试");
        if (result == -1) throw new RuntimeException("库存不足");
        if (result == -2) throw new RuntimeException("您已经抢购过了");
        if (result == -3) throw new RuntimeException("商品不存在");

        // 6. 异步发送Kafka消息（流量削峰，Kafka不可用时跳过）
        // kafkaOrderProcessor.sendSeckillMessage(productId, userId);

        // 7. 同步落库订单
        SeckillOrder order = createOrder(product, userId);

        // 8. 缓存订单信息（5分钟过期，用于查询结果）
        String orderKey = ORDER_KEY_PREFIX + userId + ":" + productId;
        redisTemplate.opsForValue().set(orderKey, order.getId(), 5, TimeUnit.MINUTES);

        // 9. 失效本地库存缓存
        stockCache.invalidate(stockKey);

        log.info("用户{}秒杀商品{}成功，订单号：{}", userId, productId, order.getId());
        return order;
    }

    @Transactional
    protected SeckillOrder createOrder(SeckillProduct product, Long userId) {
        SeckillOrder order = new SeckillOrder();
        order.setUserId(userId);
        order.setProductId(product.getId());
        order.setProductName(product.getName());
        order.setPrice(product.getSeckillPrice());
        order.setQuantity(1);
        order.setStatus(0);
        order.setCreateTime(LocalDateTime.now());
        orderMapper.insert(order);
        return order;
    }

    @Override
    @SentinelResource(value = "seckill:result", blockHandler = "resultBlockHandler")
    public Long getSeckillResult(Long productId, Long userId) {
        String orderKey = ORDER_KEY_PREFIX + userId + ":" + productId;

        // 从Redis直接查
        Object orderId = redisTemplate.opsForValue().get(orderKey);
        if (orderId != null) {
            if (orderId instanceof Long) return (Long) orderId;
            if (orderId instanceof Integer) return ((Integer) orderId).longValue();
            try { return Long.valueOf(orderId.toString()); } catch (Exception ignored) {}
        }

        // 缓存没有则查数据库
        LambdaQueryWrapper<SeckillOrder> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SeckillOrder::getProductId, productId)
                .eq(SeckillOrder::getUserId, userId);
        SeckillOrder order = orderMapper.selectOne(wrapper);
        return order == null ? null : order.getId();
    }

    /**
     * Sentinel 限流降级处理方法
     */
    public SeckillOrder seckillBlockHandler(Long productId, Long userId, BlockException e) {
        log.warn("秒杀接口触发限流降级: product={}, user={}", productId, userId);
        throw new RuntimeException("系统繁忙，请稍后再试");
    }

    public Long resultBlockHandler(Long productId, Long userId, BlockException e) {
        log.warn("查询接口触发限流降级: product={}, user={}", productId, userId);
        return null;
    }
}
