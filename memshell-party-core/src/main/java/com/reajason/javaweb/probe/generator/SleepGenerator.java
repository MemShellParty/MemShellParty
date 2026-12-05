package com.reajason.javaweb.probe.generator;

import com.reajason.javaweb.InvalidInputException;
import com.reajason.javaweb.buddy.TargetJreVersionVisitorWrapper;
import com.reajason.javaweb.probe.ProbeContent;
import com.reajason.javaweb.probe.config.ProbeConfig;
import com.reajason.javaweb.probe.config.SleepConfig;
import com.reajason.javaweb.probe.config.SleepRule;
import com.reajason.javaweb.probe.payload.ServerProbe;
import com.reajason.javaweb.probe.payload.sleep.SleepServer;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.dynamic.DynamicType;
import com.reajason.javaweb.utils.StringUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static net.bytebuddy.matcher.ElementMatchers.named;

/**
 * @author ReaJason
 * @since 2025/6/29
 */
public class SleepGenerator extends ByteBuddyShellGenerator<SleepConfig> {


    public SleepGenerator(ProbeConfig probeConfig, SleepConfig probeContentConfig) {
        super(probeConfig, probeContentConfig);
    }

    @Override
    protected DynamicType.Builder<?> build(ByteBuddy buddy) {
        ProbeContent detectContent = probeConfig.getProbeContent();
        if (ProbeContent.Server.equals(detectContent)) {
            List<SleepRule> rules = probeContentConfig.getEffectiveSleepRules();
            if (rules.isEmpty()) {
                throw new InvalidInputException("sleepProbe at least one rule must be specified");
            }
            StringBuilder encodedRules = new StringBuilder();
            Set<String> servers = new HashSet<>();
            for (int i = 0; i < rules.size(); i++) {
                SleepRule rule = rules.get(i);
                if (rule == null || rule.getSleepSeconds() <= 0) {
                    throw new InvalidInputException("sleepProbe sleepSeconds must be greater than 0 at index " + i);
                }
                if (StringUtils.isBlank(rule.getServer())) {
                    throw new InvalidInputException("sleepProbe server must be specified at index " + i);
                }
                if (!servers.add(rule.getServer())) {
                    throw new InvalidInputException("sleepProbe duplicate server at index " + i + ": " + rule.getServer());
                }
                for (int j = 0; j < rule.getServer().length(); j++) {
                    if (Character.isISOControl(rule.getServer().charAt(j))) {
                        throw new InvalidInputException("sleepProbe server must not contain control characters at index " + i);
                    }
                }
                if (encodedRules.length() > 0) {
                    encodedRules.append('\u001e');
                }
                encodedRules.append(rule.getServer()).append('\u001f').append(rule.getSleepSeconds());
            }
            return buddy.redefine(SleepServer.class)
                    .name(probeConfig.getShellClassName())
                    .visit(TargetJreVersionVisitorWrapper.DEFAULT)
                    .field(named("sleepRules")).value(encodedRules.toString())
                    .visit(Advice.to(ServerProbe.class).on(named("getServer")));
        }
        throw new InvalidInputException("sleepProbe not supported for " + detectContent);
    }
}