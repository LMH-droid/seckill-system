# 秒杀系统（Seckill System）

一个面向高并发场景的秒杀（限时抢购）后端实现，重点解决三个问题：
**超卖、接口被打穿、数据库被压垮**。

项目包含完整的分层代码、Redis Lua 原子扣减脚本、本地+分布式两级缓存、
以及一套可复现的压测方案与实测数据。

---

## 一、技术栈

| 层 | 技术选型 |
|---|---|
| 运行时 | JDK 21 |
| 框架 | Spring Boot 3.2.0 |
| 持久层 | MyBatis-Plus 3.5.5 + MySQL 8 |
| 缓存 | Redis 7（L2）+ Caffeine（L1） |
| 原子性 | Redis Lua 脚本 + Redisson 分布式锁 |
| 限流降级 | Alibaba Sentinel |
| 队列削峰 | Kafka（可选，默认关闭） |
| 链路追踪 | Micrometer Tracing + Zipkin |
| 工具 | Lombok / Hutool / Guava（布隆过滤器） |

## 二、核心链路设计

一次秒杀请求依次穿过下面六道关口，越靠前成本越低：

```
客户端
  │
  ├─① 布隆过滤器（Guava BloomFilter, 100w 容量, 1% 误判率）
  │     拦住非法/不存在的 productId，防缓存穿透
  │
  ├─② 参数与时间窗校验
  │     校验 productId/userId 非空、当前时间是否在秒杀区间内
  │
  ├─③ 商品信息读取：Caffeine(L1) → Redis(L2) → MySQL
  │     热点商品信息不打 DB
  │
  ├─④ Redis Lua 脚本原子扣减（关键）
  │     一个脚本内完成：查重购 → 判库存 → 扣减 → 记录购买用户
  │     整个脚本在 Redis 单线程内原子执行，杜绝超卖
  │
  ├─⑤ Kafka 异步下单（可选）
  │     流量削峰，同步链路只负责扣库存返回结果
  │
  └─⑥ 订单落库 + 结果缓存（5 分钟，供轮询查询）
```

### 为什么扣库存必须用 Lua 而不是分布式锁

`GET stock → 判断 → DECR` 这三步如果是三次单独命令，中间会被其他请求插入，
产生超卖。用 Lua 脚本把三步打包成一个原子操作，Redis 保证脚本执行期间不插入
其他命令，**从根上消除竞态**，比 Redisson 加锁更轻、吞吐更高。

分布式锁仍然保留在依赖里，用于那些「必须跨多次 Redis 交互」的复合场景；
单纯扣库存这条路径上，Lua 已经足够。

### Lua 脚本的返回值约定

`src/main/resources/lua/deductStock.lua` 用负数表达业务失败原因，避免抛异常开销：

| 返回值 | 含义 |
|---|---|
| `>= 0` | 成功，值为扣减后的剩余库存 |
| `-1` | 库存不足 |
| `-2` | 该用户已购买过（幂等表 `seckill:users:{pid}`） |
| `-3` | 商品不存在（库存 key 缺失） |

## 三、目录结构

```
seckill-system/
├── pom.xml
├── benchmark.py                      # Python 压测脚本（ThreadPoolExecutor）
├── seckill-benchmark-report.json     # 压测结果原始数据
└── src/main/
    ├── java/com/seckill/
    │   ├── SeckillApplication.java
    │   ├── config/
    │   │   ├── CaffeineConfig.java   # L1 缓存配置
    │   │   ├── RedisConfig.java      # RedisTemplate + Lua 脚本注册
    │   │   ├── LuaScriptConfig.java
    │   │   └── SentinelConfig.java
    │   ├── controller/
    │   │   ├── SeckillController.java
    │   │   └── TestController.java
    │   ├── service/
    │   │   ├── SeckillService.java
    │   │   ├── StockCacheService.java
    │   │   ├── BloomFilterService.java
    │   │   ├── KafkaOrderProcessor.java
    │   │   └── impl/
    │   │       ├── SeckillServiceImpl.java      # 核心业务
    │   │       ├── StockCacheServiceImpl.java   # 启动预热库存
    │   │       └── KafkaOrderProcessorImpl.java
    │   ├── entity/                   # SeckillProduct / SeckillOrder
    │   └── mapper/                   # MyBatis-Plus Mapper
    └── resources/
        ├── application.yml
        └── lua/deductStock.lua       # 原子扣减脚本
```

## 四、接口

| 方法 | 路径 | 说明 |
|---|---|---|
| `POST` | `/seckill/{productId}?userId=xxx` | 执行秒杀，返回订单 |
| `GET` | `/seckill/result/{productId}?userId=xxx` | 查询秒杀结果（异步下单时轮询用） |

两个接口都挂了 `@SentinelResource`，并各自实现了 `blockHandler`，
触发限流时返回明确的「系统繁忙」而非 500 堆栈。

## 五、快速开始

### 1. 准备中间件

```bash
# MySQL：建库 seckill
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS seckill DEFAULT CHARSET utf8mb4;"

# Redis
redis-server

# Kafka（可选，不启动也能跑，相关代码默认注释）
```

### 2. 配置

项目目录下所有敏感项均已改为**环境变量占位**，默认值只够本地跑通：

```bash
export DB_HOST=localhost
export DB_USER=root
export DB_PASSWORD=your_password
export DB_NAME=seckill
export REDIS_HOST=localhost
export REDIS_PORT=6379
```

### 3. 启动

```bash
mvn clean package -DskipTests
java -jar target/seckill-system-1.0-SNAPSHOT.jar
```

启动时 `StockCacheServiceImpl.afterPropertiesSet()` 会自动把商品与库存预热进 Redis。

### 4. 压测

```bash
python benchmark.py
```

`benchmark.py` 用 `ThreadPoolExecutor` 起 100 并发、每请求独立 userId，
预热 500 次后统计 5000 次主压。

## 六、实测数据

`seckill-benchmark-report.json` 是一次真实运行的原始记录：

| 指标 | 值 |
|---|---|
| 并发 | 100 |
| 总请求 | 5000 |
| 成功 | 5000 |
| 业务错误 / 超时 | 0 / 0 |
| 总耗时 | 18.43 s |
| 整体 QPS | 271 |
| P50 延迟 | 139.3 ms |
| P90 延迟 | 995.2 ms |
| P99 延迟 | 1522.3 ms |
| 超卖数量 | **0** |

测试环境为单机 Windows 10 / i7 8 核 / 16G，MySQL 与 Redis 都在本机，
压测客户端本身跑在同一台机器上（Python GIL + TCP 连接开销都算在结果里）。

### 这个数字说明了什么

**271 QPS 不代表系统上限**，它反映的是「单机同机压测 + Python 客户端」这条链路的瓶颈。
真正有价值的是两点：

1. **5000 次并发请求，超卖数 = 0** —— Lua 脚本的原子性得到了验证；
2. **成功率 100%、无业务错误** —— 幂等判定（重复购买）与库存判定都按预期工作。

如果想测出更高吞吐，正确做法是：
- 压测工具换成 `wrk` 或 `JMeter`（脱离 GIL 与 Python 层开销）
- 压测机与被压机分离
- 把同步落库改成纯 Kafka 异步，让同步链路只剩 Lua 一次往返

## 七、已知局限

- Kafka 相关代码保留但默认注释掉了（没有 broker 时启动会报错），接入即可启用；
- 订单表没有分库分表，10w+ 订单量级下写入会成为新瓶颈；
- 本地缓存 Caffeine 与 Redis 之间缺少主动的失效广播，多实例部署时需要补 Pub/Sub 或 Canal；
- 压测脚本是单机 Python，数值只能横向比较，不能当绝对容量指标。

## 八、License

MIT
