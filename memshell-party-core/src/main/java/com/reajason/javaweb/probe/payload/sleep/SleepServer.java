package com.reajason.javaweb.probe.payload.sleep;

/**
 * @author ReaJason
 * @since 2025/7/31
 */
public class SleepServer {

    private static String sleepRules;
    // staticInitialize 会在类初始化时自构造，随后注入方仍会调用构造器，休眠逻辑只能执行一次。
    private static boolean started;

    public SleepServer() {
        if (started) {
            return;
        }
        started = true;
        try {
            // ServerProbe 可能返回 SpringWebMvc,Tomcat、Struts2,Tomcat 这类框架前缀拼接的类型，用 contains 命中容器类型。
            // 规则按用户配置顺序匹配，首条命中后结束，避免多个 contains 命中时累加休眠。
            String detected = getServer();
            if (detected != null && sleepRules != null) {
                String[] rules = sleepRules.split("\u001e");
                for (String rule : rules) {
                    int separator = rule.lastIndexOf('\u001f');
                    if (separator <= 0) {
                        continue;
                    }
                    if (detected.contains(rule.substring(0, separator))) {
                        Thread.sleep(1000L * Integer.parseInt(rule.substring(separator + 1)));
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private String getServer() {
        return null;
    }
}
