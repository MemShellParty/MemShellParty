package com.reajason.javaweb.integration.probe.tomcat;

import com.reajason.javaweb.Server;
import com.reajason.javaweb.probe.ProbeContent;
import com.reajason.javaweb.probe.ProbeMethod;
import com.reajason.javaweb.probe.ProbeShellGenerator;
import com.reajason.javaweb.probe.ProbeShellResult;
import com.reajason.javaweb.probe.config.ProbeConfig;
import com.reajason.javaweb.probe.config.SleepConfig;
import com.reajason.javaweb.probe.config.SleepRule;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import net.bytebuddy.jar.asm.Opcodes;
import okhttp3.*;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

import static com.reajason.javaweb.integration.ContainerTool.getUrl;
import static com.reajason.javaweb.integration.ContainerTool.warFile;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author ReaJason
 * @since 2025/8/12
 */
@Slf4j
@Testcontainers
public class Tomcat8SleepServerContainerTest {
    public static final String imageName = "tomcat:8-jre8";

    @Container
    public final static GenericContainer<?> container = new GenericContainer<>(imageName)
            .withCopyToContainer(warFile, "/usr/local/tomcat/webapps/app.war")
            .waitingFor(Wait.forHttp("/app"))
            .withExposedPorts(8080);

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .readTimeout(60, TimeUnit.SECONDS)
            .build();

    @Test
    void testSleepServerDetection() {
        String url = getUrl(container);
        assertFalse(sleepDetectionIsOk(url, Server.Jetty, Opcodes.V1_8) > 5_000_000_000L);
        assertTrue(sleepDetectionIsOk(url, Server.Tomcat, Opcodes.V1_8) > 5_000_000_000L);
    }

    @Test
    void testMultiRuleSleepServerDetection() {
        String url = getUrl(container);
        SleepConfig multiRuleConfig = SleepConfig.builder()
                .sleepRules(Arrays.asList(
                        new SleepRule(Server.Jetty, 10),
                        new SleepRule(Server.Tomcat, 5),
                        new SleepRule(Server.BES, 15),
                        new SleepRule(Server.TongWeb, 20)))
                .build();
        SleepConfig missConfig = SleepConfig.builder()
                .sleepRules(Arrays.asList(new SleepRule(Server.Jetty, 10), new SleepRule(Server.BES, 15)))
                .build();

        long matchedElapsed = sleepDetectionIsOk(url, multiRuleConfig, Opcodes.V1_8);
        assertTrue(matchedElapsed > 5_000_000_000L,
                "Tomcat should use its own 5-second rule: " + matchedElapsed);
        assertTrue(matchedElapsed < 10_000_000_000L,
                "Rules must not use the first delay or accumulate delays: " + matchedElapsed);
        assertFalse(sleepDetectionIsOk(url, missConfig, Opcodes.V1_8) > 5_000_000_000L);
    }

    @Test
    void testStaticInitializationSleepsOnlyOnce() {
        SleepConfig sleepConfig = SleepConfig.builder()
                .sleepRules(Collections.singletonList(new SleepRule(Server.Tomcat, 5)))
                .build();

        long elapsed = sleepDetectionIsOk(getUrl(container), sleepConfig, Opcodes.V1_8, true);
        assertTrue(elapsed > 5_000_000_000L, "Tomcat rule did not sleep: " + elapsed);
        assertTrue(elapsed < 9_000_000_000L,
                "Static initializer and constructor must not both sleep: " + elapsed);
    }

    @SneakyThrows
    public static long sleepDetectionIsOk(String url, String server, int targetJreVersion) {
        SleepConfig legacyConfig = SleepConfig.builder()
                .server(server)
                .seconds(5)
                .build();
        return sleepDetectionIsOk(url, legacyConfig, targetJreVersion);
    }

    @SneakyThrows
    private static long sleepDetectionIsOk(String url, SleepConfig sleepConfig, int targetJreVersion) {
        return sleepDetectionIsOk(url, sleepConfig, targetJreVersion, false);
    }

    @SneakyThrows
    private static long sleepDetectionIsOk(
            String url, SleepConfig sleepConfig, int targetJreVersion, boolean staticInitialize) {
        ProbeConfig probeConfig = ProbeConfig.builder()
                .probeMethod(ProbeMethod.Sleep)
                .probeContent(ProbeContent.Server)
                .debug(true)
                .shrink(true)
                .staticInitialize(staticInitialize)
                .targetJreVersion(targetJreVersion)
                .build();
        ProbeShellResult probeResult = ProbeShellGenerator.generate(probeConfig, sleepConfig);
        String content = probeResult.getShellBytesBase64Str();
        RequestBody requestBody = new FormBody.Builder()
                .add("data", content)
                .build();
        Request request = new Request.Builder()
                .header("Content-Type", "application/x-www-form-urlencoded")
                .url(url + "/b64").post(requestBody)
                .build();
        long startTime = System.nanoTime();
        try (Response response = CLIENT.newCall(request).execute()) {
            assertEquals(200, response.code());
            long endTime = System.nanoTime();
            return endTime - startTime;
        }
    }
}
