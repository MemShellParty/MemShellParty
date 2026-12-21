package com.reajason.javaweb.probe.config;

import com.reajason.javaweb.InvalidInputException;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @author ReaJason
 * @since 2025/8/1
 */
@Getter
@SuperBuilder
@ToString
public class SleepConfig extends ProbeContentConfig {
    private List<SleepRule> sleepRules;

    /**
     * @deprecated 使用 {@link #sleepRules}；保留该字段以兼容现有 Java SDK 调用。
     */
    @Deprecated
    private String server;

    /**
     * @deprecated 使用 {@link SleepRule#getSleepSeconds()}。
     */
    @Deprecated
    private int seconds;

    /**
     * 将旧版单服务配置归一化为一条规则，新规则列表保持调用方给定的匹配顺序。
     */
    public List<SleepRule> getEffectiveSleepRules() {
        boolean hasRules = sleepRules != null && !sleepRules.isEmpty();
        boolean hasLegacyRule = server != null || seconds != 0;
        if (hasRules && hasLegacyRule) {
            throw new InvalidInputException("sleepProbe must not mix sleepRules with legacy server/seconds");
        }
        if (hasRules) {
            return new ArrayList<SleepRule>(sleepRules);
        }
        if (hasLegacyRule) {
            return Collections.singletonList(new SleepRule(server, seconds));
        }
        return Collections.emptyList();
    }
}
