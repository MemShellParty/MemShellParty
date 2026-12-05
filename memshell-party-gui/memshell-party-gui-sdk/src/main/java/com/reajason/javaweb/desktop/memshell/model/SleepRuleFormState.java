package com.reajason.javaweb.desktop.memshell.model;

/**
 * Swing 表单中的一条 Sleep 规则。秒数保留文本，确保非法输入能被校验而不是被静默替换。
 */
public class SleepRuleFormState {
    private String server;
    private String seconds;

    public SleepRuleFormState() {
        this("Tomcat", "5");
    }

    public SleepRuleFormState(String server, String seconds) {
        this.server = server;
        this.seconds = seconds;
    }

    public SleepRuleFormState copy() {
        return new SleepRuleFormState(server, seconds);
    }

    public String getServer() {
        return server;
    }

    public void setServer(String server) {
        this.server = server;
    }

    public String getSeconds() {
        return seconds;
    }

    public void setSeconds(String seconds) {
        this.seconds = seconds;
    }
}
