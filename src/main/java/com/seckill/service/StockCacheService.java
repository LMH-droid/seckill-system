package com.seckill.service;

public interface StockCacheService {
    /**
     * 加载商品库存到Redis
     */
    void loadStockToCache();

    /**
     * 获取Redis中的库存
     */
    Integer getStockFromCache(Long productId);

    /**
     * 检查用户是否已抢购过
     */
    boolean hasUserPurchased(Long productId, Long userId);

    /**
     * 记录已抢购用户
     */
    void addPurchasedUser(Long productId, Long userId);
}