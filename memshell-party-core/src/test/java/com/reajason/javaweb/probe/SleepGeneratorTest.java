package com.reajason.javaweb.probe;

import com.reajason.javaweb.InvalidInputException;
import com.reajason.javaweb.Server;
import com.reajason.javaweb.probe.config.ProbeConfig;
import com.reajason.javaweb.probe.config.SleepConfig;
import com.reajason.javaweb.probe.config.SleepRule;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sleep 多规则探测的公共生成入口与真实构造方法行为。
 */
class SleepGeneratorTest {

    @Test
    void multiRuleProbeSleepsForMatchingRuleOnly() throws Exception {
        ProbeShellResult result = ProbeShellGenerator.generate(
                ProbeConfig.builder()
                        .probeMethod(ProbeMethod.Sleep)
                        .probeContent(ProbeContent.Server)
                        .shellClassName("com.example.MultiRuleSleepProbe")
                        .build(),
                SleepConfig.builder()
                        .sleepRules(Arrays.asList(
                                new SleepRule(Server.Tomcat, 5),
                                new SleepRule(Server.Unknown, 1)))
                        .build());

        long start = System.nanoTime();
        instantiate(result);
        long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;

        // 测试 JVM 没有容器特征，ServerProbe 返回 Unknown，应命中第二条 1 秒规则，
        // 而不是使用第一条 5 秒规则，也不能把两条规则累加。
        assertTrue(elapsedMillis >= 900L, "matching rule did not sleep: " + elapsedMillis + "ms");
        assertTrue(elapsedMillis < 4_000L, "unexpected rule or cumulative sleep: " + elapsedMillis + "ms");
    }

    @Test
    void firstMatchingRuleWinsWhenServerPatternsOverlap() throws Exception {
        ProbeShellResult result = ProbeShellGenerator.generate(
                ProbeConfig.builder()
                        .probeMethod(ProbeMethod.Sleep)
                        .probeContent(ProbeContent.Server)
                        .shellClassName("com.example.FirstMatchSleepProbe")
                        .build(),
                SleepConfig.builder()
                        .sleepRules(Arrays.asList(new SleepRule("Un", 1), new SleepRule(Server.Unknown, 5)))
                        .build());

        long start = System.nanoTime();
        instantiate(result);
        long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;

        assertTrue(elapsedMillis >= 900L, "first rule did not sleep: " + elapsedMillis + "ms");
        assertTrue(elapsedMillis < 4_000L, "later matching rule accumulated delay: " + elapsedMillis + "ms");
    }

    @Test
    void legacySingleRuleProbeStillSleeps() throws Exception {
        ProbeShellResult result = ProbeShellGenerator.generate(
                ProbeConfig.builder()
                        .probeMethod(ProbeMethod.Sleep)
                        .probeContent(ProbeContent.Server)
                        .shellClassName("com.example.LegacySleepProbe")
                        .build(),
                SleepConfig.builder().server(Server.Unknown).seconds(1).build());

        long start = System.nanoTime();
        instantiate(result);
        long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;

        assertTrue(elapsedMillis >= 900L, "legacy rule did not sleep: " + elapsedMillis + "ms");
    }

    @Test
    void staticInitializationDoesNotSleepTwice() throws Exception {
        ProbeShellResult result = ProbeShellGenerator.generate(
                ProbeConfig.builder()
                        .probeMethod(ProbeMethod.Sleep)
                        .probeContent(ProbeContent.Server)
                        .shellClassName("com.example.StaticInitializeSleepProbe")
                        .staticInitialize(true)
                        .build(),
                SleepConfig.builder()
                        .sleepRules(Collections.singletonList(new SleepRule(Server.Unknown, 2)))
                        .build());

        long start = System.nanoTime();
        instantiate(result);
        long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;

        assertTrue(elapsedMillis >= 1_900L, "static initialization did not sleep: " + elapsedMillis + "ms");
        assertTrue(elapsedMillis < 3_500L, "static initialization slept more than once: " + elapsedMillis + "ms");
    }

    @Test
    void invalidSleepRuleConfigsAreRejected() {
        assertAll(
                () -> assertInvalid(SleepConfig.builder().build(), "at least one"),
                () -> assertInvalid(SleepConfig.builder()
                        .sleepRules(Arrays.asList(new SleepRule(Server.Tomcat, 5), new SleepRule(Server.Tomcat, 10)))
                        .build(), "duplicate"),
                () -> assertInvalid(SleepConfig.builder()
                        .sleepRules(Collections.singletonList(new SleepRule(Server.Tomcat, 5)))
                        .server(Server.Jetty).seconds(10).build(), "must not mix"),
                () -> assertInvalid(SleepConfig.builder()
                        .sleepRules(Collections.singletonList(new SleepRule("Tom\u001fcat", 5)))
                        .build(), "control characters"),
                () -> assertInvalid(SleepConfig.builder()
                        .sleepRules(Collections.singletonList(new SleepRule(" ", 5)))
                        .build(), "server"),
                () -> assertInvalid(SleepConfig.builder()
                        .sleepRules(Collections.singletonList(new SleepRule(Server.Tomcat, 0)))
                        .build(), "sleepSeconds"));
    }

    private static void assertInvalid(SleepConfig config, String expectedMessage) {
        InvalidInputException exception = assertThrows(InvalidInputException.class, () ->
                ProbeShellGenerator.generate(ProbeConfig.builder()
                        .probeMethod(ProbeMethod.Sleep)
                        .probeContent(ProbeContent.Server)
                        .build(), config));
        assertTrue(exception.getMessage().contains(expectedMessage), exception.getMessage());
    }

    private static void instantiate(ProbeShellResult result) throws Exception {
        byte[] bytes = result.getShellBytes();
        ClassLoader loader = new ClassLoader(SleepGeneratorTest.class.getClassLoader()) {
        };
        java.lang.reflect.Method define = ClassLoader.class.getDeclaredMethod(
                "defineClass", String.class, byte[].class, int.class, int.class);
        define.setAccessible(true);
        Class<?> clazz = (Class<?>) define.invoke(loader, result.getShellClassName(), bytes, 0, bytes.length);
        clazz.newInstance();
    }
}
