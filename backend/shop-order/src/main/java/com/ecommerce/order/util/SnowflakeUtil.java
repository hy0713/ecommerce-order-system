package com.ecommerce.order.util;

import cn.hutool.core.lang.Snowflake;
import cn.hutool.core.util.IdUtil;
import lombok.extern.slf4j.Slf4j;

import java.net.InetAddress;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
public final class SnowflakeUtil {

    private static final long NODE_ID_MASK = 31L;

    private static final Snowflake SNOWFLAKE = createSnowflake();

    private SnowflakeUtil() {
    }

    private static Snowflake createSnowflake() {
        long workerId = resolveWorkerId();
        long datacenterId = resolveDatacenterId();
        log.info("Snowflake 初始化：workerId={}, datacenterId={}", workerId, datacenterId);
        return IdUtil.getSnowflake(workerId, datacenterId);
    }

    private static long resolveWorkerId() {
        Long fromEnv = readEnv("SNOWFLAKE_WORKER_ID");
        if (fromEnv != null) {
            return fromEnv & NODE_ID_MASK;
        }
        long pid;
        try {
            pid = ProcessHandle.current().pid();
        } catch (Exception e) {
            pid = ThreadLocalRandom.current().nextLong();
        }
        return pid & NODE_ID_MASK;
    }

    private static long resolveDatacenterId() {
        Long fromEnv = readEnv("SNOWFLAKE_DATACENTER_ID");
        if (fromEnv != null) {
            return fromEnv & NODE_ID_MASK;
        }
        long hash;
        try {
            InetAddress local = InetAddress.getLocalHost();
            hash = (local.getHostName() + '|' + local.getHostAddress()).hashCode();
        } catch (Exception e) {
            log.warn("获取本机地址失败，datacenterId 退化为随机值：{}", e.getMessage());
            hash = ThreadLocalRandom.current().nextLong();
        }
        return hash & NODE_ID_MASK;
    }

    private static Long readEnv(String name) {
        String raw = System.getenv(name);
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            log.warn("环境变量 {} 非法（{}），已忽略", name, raw);
            return null;
        }
    }

    public static long nextId() {
        return SNOWFLAKE.nextId();
    }

    public static String nextIdStr() {
        return SNOWFLAKE.nextIdStr();
    }
}
