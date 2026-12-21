package com.reajason.javaweb.desktop.memshell.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 探测马生成器表单状态，字段与 web 端 ProbeShellFormSchema 对齐。
 */
public class ProbeShellFormState {
    private String probeMethod = "ResponseBody";
    private String probeContent = "Command";
    private String shellClassName = "";
    private String targetJdkVersion = "50";
    private boolean debug;
    private boolean byPassJavaModule;
    private boolean lambdaSuffix;
    private boolean shrink = true;
    private boolean staticInitialize = true;
    private boolean obfuscation;
    private String obfuscationOptions = "";

    // ResponseBody/ResponseHeader：目标服务 + 回显参数/命令模板；ResponseHeader 另有回显头名
    private String server = "Tomcat";
    private String reqParamName = "";
    private String commandTemplate = "";
    private String respHeaderName = "";
    // DNSLog：域名
    private String host = "";
    // Sleep：有序服务/秒数规则；秒数保留文本以便显示行内校验错误
    private final List<SleepRuleFormState> sleepRules = new ArrayList<SleepRuleFormState>();

    private String packingMethod = "";

    /**
     * 结果级字节码扩展开关：extensionId -> checked；默认值由控制器按 SPI 目录补齐。
     */
    private final Map<String, Boolean> bytecodeExtensions = new LinkedHashMap<String, Boolean>();

    public ProbeShellFormState() {
        resetSleepRules();
    }

    public ProbeShellFormState copy() {
        ProbeShellFormState c = new ProbeShellFormState();
        c.probeMethod = probeMethod;
        c.probeContent = probeContent;
        c.shellClassName = shellClassName;
        c.targetJdkVersion = targetJdkVersion;
        c.debug = debug;
        c.byPassJavaModule = byPassJavaModule;
        c.lambdaSuffix = lambdaSuffix;
        c.shrink = shrink;
        c.staticInitialize = staticInitialize;
        c.obfuscation = obfuscation;
        c.obfuscationOptions = obfuscationOptions;
        c.server = server;
        c.reqParamName = reqParamName;
        c.commandTemplate = commandTemplate;
        c.respHeaderName = respHeaderName;
        c.host = host;
        c.sleepRules.clear();
        for (SleepRuleFormState rule : sleepRules) {
            c.sleepRules.add(rule.copy());
        }
        c.packingMethod = packingMethod;
        c.bytecodeExtensions.putAll(bytecodeExtensions);
        return c;
    }

    public Map<String, Boolean> getBytecodeExtensions() {
        return bytecodeExtensions;
    }

    public boolean isBytecodeExtensionEnabled(String id) {
        return Boolean.TRUE.equals(bytecodeExtensions.get(id));
    }

    public void setBytecodeExtension(String id, boolean enabled) {
        if (id != null && !id.trim().isEmpty()) {
            bytecodeExtensions.put(id.trim(), enabled);
        }
    }

    public String getProbeMethod() {
        return probeMethod;
    }

    public void setProbeMethod(String probeMethod) {
        this.probeMethod = probeMethod;
    }

    public String getProbeContent() {
        return probeContent;
    }

    public void setProbeContent(String probeContent) {
        this.probeContent = probeContent;
    }

    public String getShellClassName() {
        return shellClassName;
    }

    public void setShellClassName(String shellClassName) {
        this.shellClassName = shellClassName;
    }

    public String getTargetJdkVersion() {
        return targetJdkVersion;
    }

    public void setTargetJdkVersion(String targetJdkVersion) {
        this.targetJdkVersion = targetJdkVersion;
    }

    public boolean isDebug() {
        return debug;
    }

    public void setDebug(boolean debug) {
        this.debug = debug;
    }

    public boolean isByPassJavaModule() {
        return byPassJavaModule;
    }

    public void setByPassJavaModule(boolean byPassJavaModule) {
        this.byPassJavaModule = byPassJavaModule;
    }

    public boolean isLambdaSuffix() {
        return lambdaSuffix;
    }

    public void setLambdaSuffix(boolean lambdaSuffix) {
        this.lambdaSuffix = lambdaSuffix;
    }

    public boolean isShrink() {
        return shrink;
    }

    public void setShrink(boolean shrink) {
        this.shrink = shrink;
    }

    public boolean isStaticInitialize() {
        return staticInitialize;
    }

    public void setStaticInitialize(boolean staticInitialize) {
        this.staticInitialize = staticInitialize;
    }

    public boolean isObfuscation() {
        return obfuscation;
    }

    public void setObfuscation(boolean obfuscation) {
        this.obfuscation = obfuscation;
    }

    public String getObfuscationOptions() {
        return obfuscationOptions;
    }

    public void setObfuscationOptions(String obfuscationOptions) {
        this.obfuscationOptions = obfuscationOptions == null ? "" : obfuscationOptions;
    }

    public String getServer() {
        return server;
    }

    public void setServer(String server) {
        this.server = server;
    }

    public String getReqParamName() {
        return reqParamName;
    }

    public void setReqParamName(String reqParamName) {
        this.reqParamName = reqParamName;
    }

    public String getCommandTemplate() {
        return commandTemplate;
    }

    public void setCommandTemplate(String commandTemplate) {
        this.commandTemplate = commandTemplate;
    }

    public String getRespHeaderName() {
        return respHeaderName;
    }

    public void setRespHeaderName(String respHeaderName) {
        this.respHeaderName = respHeaderName;
    }

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public List<SleepRuleFormState> getSleepRules() {
        return Collections.unmodifiableList(sleepRules);
    }

    public void setSleepRules(List<SleepRuleFormState> rules) {
        sleepRules.clear();
        if (rules != null) {
            for (SleepRuleFormState rule : rules) {
                sleepRules.add(rule == null ? new SleepRuleFormState(null, null) : rule.copy());
            }
        }
    }

    public void resetSleepRules() {
        sleepRules.clear();
        sleepRules.add(new SleepRuleFormState());
    }

    public void addSleepRule(String server, String seconds) {
        sleepRules.add(new SleepRuleFormState(server, seconds));
    }

    public void removeSleepRule(int index) {
        if (index >= 0 && index < sleepRules.size()) {
            sleepRules.remove(index);
        }
    }

    public void moveSleepRule(int index, int offset) {
        int target = index + offset;
        if (index < 0 || index >= sleepRules.size() || target < 0 || target >= sleepRules.size()) {
            return;
        }
        SleepRuleFormState rule = sleepRules.remove(index);
        sleepRules.add(target, rule);
    }

    public void updateSleepRuleServer(int index, String server) {
        if (index >= 0 && index < sleepRules.size()) {
            sleepRules.get(index).setServer(server);
        }
    }

    public void updateSleepRuleSeconds(int index, String seconds) {
        if (index >= 0 && index < sleepRules.size()) {
            sleepRules.get(index).setSeconds(seconds);
        }
    }

    /**
     * @deprecated 使用 {@link #getSleepRules()}；旧单规则调用读写第一条。
     */
    @Deprecated
    public String getSleepServer() {
        return firstSleepRule().getServer();
    }

    /**
     * @deprecated 使用 {@link #updateSleepRuleServer(int, String)}。
     */
    @Deprecated
    public void setSleepServer(String sleepServer) {
        firstSleepRule().setServer(sleepServer);
    }

    /**
     * @deprecated 使用 {@link #getSleepRules()}；旧单规则调用读写第一条。
     */
    @Deprecated
    public String getSeconds() {
        return firstSleepRule().getSeconds();
    }

    /**
     * @deprecated 使用 {@link #updateSleepRuleSeconds(int, String)}。
     */
    @Deprecated
    public void setSeconds(String seconds) {
        firstSleepRule().setSeconds(seconds);
    }

    private SleepRuleFormState firstSleepRule() {
        if (sleepRules.isEmpty()) {
            sleepRules.add(new SleepRuleFormState());
        }
        return sleepRules.get(0);
    }

    public String getPackingMethod() {
        return packingMethod;
    }

    public void setPackingMethod(String packingMethod) {
        this.packingMethod = packingMethod;
    }
}
