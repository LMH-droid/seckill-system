package com.seckill.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("seckill_product")
public class SeckillProduct {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;              // long → Long（包装类型）

    private String name;
    private BigDecimal price;
    private BigDecimal seckillPrice;
    private Integer stock;
    private LocalDateTime startTime;  // startime → startTime（修正拼写）
    private LocalDateTime endTime;

    @Version
    private Integer version;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}