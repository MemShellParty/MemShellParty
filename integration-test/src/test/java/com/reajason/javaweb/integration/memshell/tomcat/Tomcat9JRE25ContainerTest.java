package com.reajason.javaweb.integration.memshell.tomcat;

import com.reajason.javaweb.integration.AbstractContainerTest;
import com.reajason.javaweb.integration.ContainerTestConfig;
import com.reajason.javaweb.integration.ShellAssertion;
import com.reajason.javaweb.memshell.ShellType;
import com.reajason.javaweb.packer.Packers;
import net.bytebuddy.jar.asm.Opcodes;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

/**
 * @author ReaJason
 * @since 2026/12/15
 */
@Testcontainers
public class Tomcat9JRE25ContainerTest extends AbstractContainerTest {
    private static final ContainerTestConfig CONFIG = ContainerTestConfig.tomcat("tomcat:9.0.125-jre25-temurin-noble")
            .targetJdkVersion(Opcodes.V25)
            .agentPersist(true)
            .filelessAgent(true)
            .supportedShellTypes(List.of(
                    ShellType.FILTER,
                    ShellType.SERVLET,
                    ShellType.LISTENER,
                    ShellType.VALVE,
                    ShellType.PROXY_VALVE,
                    ShellType.WEBSOCKET,
                    ShellType.RAW_WEBSOCKET,
                    ShellType.UPGRADE,
                    ShellType.AGENT_FILTER_CHAIN,
                    ShellType.CATALINA_AGENT_CONTEXT_VALVE
            ))
            // JDK 15+ 已移除 Nashorn，ScriptEngine 打包方式不可用
            .testPackers(List.of(Packers.JSP, Packers.AgentJarWithJREAttacher))
            .probeShellTypes(List.of(
                    ShellType.FILTER,
                    ShellType.SERVLET,
                    ShellType.LISTENER,
                    ShellType.VALVE,
                    ShellType.PROXY_VALVE,
                    ShellType.WEBSOCKET,
                    ShellType.RAW_WEBSOCKET
            ))
            .build();

    static Network network = newNetwork();
    @Container
    public static final GenericContainer<?> python = buildPythonContainer(network);

    @Container
    public static final GenericContainer<?> container = buildContainer(CONFIG, network);

    @Override
    protected ContainerTestConfig getConfig() {
        return CONFIG;
    }

    @Test
    void testListProcessAndAttachAll() {
        ShellAssertion.testListProcessAndAttachAll(getUrl(), getConfig(), ShellType.AGENT_FILTER_CHAIN, getContainer());
    }
}
