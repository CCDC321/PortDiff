package com.ccdc321.jianwei.diff

/**
 * 属性差异的可读性分类。
 *
 * 这里只做展示层分类，不删除原始属性：JSON、HTML 和全量属性列表仍保留所有键值，
 * 避免把真实但低频的系统变化误判为“无差异”。
 */
object PropertyInsights {

    /**
     * framework/system_server 会把部分服务查询结果缓存为自增版本号属性，
     * 例如 cache_key.bluetooth.*、cache_key.telephony.*。
     * 两次采集间隔很短时这些数字也可能完全不同，不代表刷机内容发生变化。
     */
    fun isRuntimeCounter(key: String): Boolean {
        return key.startsWith("cache_key.")
    }

    fun runtimeReason(key: String): String? {
        return if (isRuntimeCounter(key)) {
            "系统服务缓存计数：数值会随查询、服务重启或运行状态变化，通常不代表 ROM 配置改变。"
        } else {
            null
        }
    }
}
