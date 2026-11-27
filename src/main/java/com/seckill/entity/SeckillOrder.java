package com.seckill.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("seckill_order")
public class SeckillOrder {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long userId;

    private Long productId;

    private String productName;

    private BigDecimal price;

    private Integer quantity;

    private Integer status;  // 0-待支付 1-已支付 2-已取消

    private LocalDateTime createTime;

    private LocalDateTime payTime;
}