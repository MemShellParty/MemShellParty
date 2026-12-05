package com.reajason.javaweb.probe.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一条 Sleep 服务识别规则：识别结果包含 server 时休眠 sleepSeconds 秒。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SleepRule {
    private String server;
    private int sleepSeconds;
}
