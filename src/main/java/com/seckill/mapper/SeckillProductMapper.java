package com.seckill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.seckill.entity.SeckillProduct;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SeckillProductMapper extends BaseMapper<SeckillProduct> {

    @Update("UPDATE seckill_product SET stock = stock - 1, version = version + 1 " +
            "WHERE id = #{productId} AND stock > 0 AND version = #{version}")
    int deductStock(Long productId, Integer version);
}