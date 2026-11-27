package com.seckill.service.impl;

import com.seckill.entity.SeckillProduct;
import com.seckill.mapper.SeckillProductMapper;
import com.seckill.service.StockCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockCacheServiceImpl implements StockCacheService, InitializingBean {

    private final SeckillProductMapper productMapper;
    private final RedisTemplate<String, Object> redisTemplate;

    // Redis key前缀
    private static final String STOCK_KEY_PREFIX = "seckill:stock:";
    private static final String PRODUCT_KEY_PREFIX = "seckill:product:";
    private static final String USER_SET_PREFIX = "seckill:users:";

    // 项目启动时自动执行（替代 @PostConstruct）
    @Override
    public void afterPropertiesSet() throws Exception {
        loadStockToCache();
    }

    @Override
    public void loadStockToCache() {
        List<SeckillProduct> products = productMapper.selectList(null);
        for (SeckillProduct product : products) {
            // 缓存商品基本信息（24小时过期）
            String productKey = PRODUCT_KEY_PREFIX + product.getId();
            redisTemplate.opsForValue().set(productKey, product, 24, TimeUnit.HOURS);

            // 缓存库存信息
            String stockKey = STOCK_KEY_PREFIX + product.getId();
            redisTemplate.opsForValue().set(stockKey, product.getStock());

            log.info("商品ID：{}，名称：{}，库存：{} 已加载到Redis",
                    product.getId(), product.getName(), product.getStock());
        }
    }

    @Override
    public Integer getStockFromCache(Long productId) {
        String key = STOCK_KEY_PREFIX + productId;
        Object stock = redisTemplate.opsForValue().get(key);
        return stock == null ? null : (Integer) stock;
    }

    @Override
    public boolean hasUserPurchased(Long productId, Long userId) {
        String key = USER_SET_PREFIX + productId;
        return Boolean.TRUE.equals(redisTemplate.opsForSet().isMember(key, userId.toString()));
    }

    @Override
    public void addPurchasedUser(Long productId, Long userId) {
        String key = USER_SET_PREFIX + productId;
        redisTemplate.opsForSet().add(key, userId.toString());
    }
}