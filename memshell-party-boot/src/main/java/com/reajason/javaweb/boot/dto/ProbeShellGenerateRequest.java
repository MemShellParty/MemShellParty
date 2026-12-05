package com.reajason.javaweb.boot.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.reajason.javaweb.InvalidInputException;
import com.reajason.javaweb.probe.config.*;
import lombok.Data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @author ReaJason
 * @since 2025/8/10
 */
@Data
public class ProbeShellGenerateRequest {
    @JsonPropertyDescription("Probe method/content selection plus generation flags")
    private ProbeConfig probeConfig;

    @JsonPropertyDescription("Probe-method-specific options: host for DNSLog, ordered sleepRules (or legacy seconds + sleepServer) for Sleep, server + reqParamName (+ respHeaderName) for ResponseBody/ResponseHeader")
    private ProbeContentConfigDTO probeContentConfig;

    @JsonProperty(required = false)
    @JsonPropertyDescription("Payload packer / output format, e.g. DefaultBase64, JSP, ScriptEngine; see memshell_capabilities. Omit or leave blank for raw Base64 of the probe class.")
    private String packer;

    @Data
    static class ProbeContentConfigDTO {
        @JsonProperty(required = false)
        @JsonPropertyDescription("DNSLog host, e.g. xxx.dnslog.cn; required when probeMethod is DNSLog")
        private String host;

        @JsonProperty(required = false)
        @JsonPropertyDescription("Legacy Sleep seconds; used when probeMethod is Sleep and sleepRules is absent")
        private int seconds;

        @JsonProperty(required = false)
        @JsonPropertyDescription("Target server for ResponseBody/ResponseHeader probe; required for those probe methods, see probeResponseServers")
        private String server;

        @JsonProperty(required = false)
        @JsonPropertyDescription("Target server for Sleep probe; required when probeMethod is Sleep and sleepRules is absent")
        private String sleepServer;

        @JsonProperty(required = false)
        @JsonPropertyDescription("Ordered Sleep rules. The first detected-server contains match sleeps for that rule's sleepSeconds and then stops")
        private List<SleepRuleDTO> sleepRules;

        @JsonProperty(required = false)
        @JsonPropertyDescription("Request parameter/header name carrying the echo input, or claiming the live request for Server + Unknown; random by default when used, omitted otherwise")
        private String reqParamName;

        @JsonProperty(required = false)
        @JsonPropertyDescription("Command execution template containing a {command} placeholder; optional")
        private String commandTemplate;

        @JsonProperty(required = false)
        @JsonPropertyDescription("Response header name for ResponseHeader probe, e.g. X-Cmd; random X- prefixed name by default. " +
                "Short header-safe ASCII results are plain text; non-ASCII or long results are Base64 encoded and split across <name>, <name>-2, ...")
        private String respHeaderName;
    }

    @Data
    static class SleepRuleDTO {
        @JsonProperty(required = true)
        @JsonPropertyDescription("Server substring to match against ServerProbe's detected type, e.g. Tomcat")
        private String server;

        @JsonProperty(required = true)
        @JsonPropertyDescription("Positive number of seconds to sleep when this rule is the first match")
        private Integer sleepSeconds;
    }

    private static SleepConfig parseSleepConfig(ProbeContentConfigDTO contentConfig) {
        boolean hasLegacyRule = contentConfig.sleepServer != null || contentConfig.seconds != 0;
        if (contentConfig.sleepRules != null) {
            if (hasLegacyRule) {
                throw new InvalidInputException("probeContentConfig must not mix sleepRules with legacy sleepServer/seconds");
            }
            List<SleepRule> rules = new ArrayList<>();
            for (int i = 0; i < contentConfig.sleepRules.size(); i++) {
                SleepRuleDTO rule = contentConfig.sleepRules.get(i);
                if (rule == null || rule.sleepSeconds == null) {
                    throw new InvalidInputException("probeContentConfig.sleepRules[" + i + "].sleepSeconds is required");
                }
                rules.add(new SleepRule(rule.server, rule.sleepSeconds));
            }
            return SleepConfig.builder().sleepRules(rules).build();
        }
        if (!hasLegacyRule) {
            return SleepConfig.builder().sleepRules(Collections.emptyList()).build();
        }
        return SleepConfig.builder()
                .sleepRules(Collections.singletonList(new SleepRule(contentConfig.sleepServer, contentConfig.seconds)))
                .build();
    }

    /**
     * @throws InvalidInputException probeConfig / probeMethod / probeContentConfig 缺失时无法猜出要生成什么，
     *                               明确报缺哪个字段，而不是在下面解引用时 NPE
     */
    public ProbeContentConfig parseProbeContentConfig() {
        if (probeConfig == null || probeConfig.getProbeMethod() == null) {
            throw new InvalidInputException("probeConfig.probeMethod is required: DNSLog, ResponseBody, ResponseHeader or Sleep");
        }
        if (probeContentConfig == null) {
            throw new InvalidInputException("probeContentConfig is required for probeMethod " + probeConfig.getProbeMethod());
        }
        return switch (probeConfig.getProbeMethod()) {
            case DNSLog -> DnsLogConfig.builder()
                    .host(probeContentConfig.host)
                    .build();
            case Sleep -> parseSleepConfig(probeContentConfig);
            case ResponseBody -> ResponseConfig.builder()
                    .reqParamName(probeContentConfig.reqParamName)
                    .commandTemplate(probeContentConfig.commandTemplate)
                    .server(probeContentConfig.server)
                    .build();
            case ResponseHeader -> ResponseConfig.builder()
                    .reqParamName(probeContentConfig.reqParamName)
                    .commandTemplate(probeContentConfig.commandTemplate)
                    .server(probeContentConfig.server)
                    .respHeaderName(probeContentConfig.respHeaderName)
                    .build();
            default -> throw new InvalidInputException("unknown probe method: " + probeConfig.getProbeMethod());
        };
    }
}
