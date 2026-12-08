package com.reajason.javaweb.integration.memshell.springwebmvc;

import com.reajason.javaweb.Server;
import com.reajason.javaweb.integration.ContainerTool;
import com.reajason.javaweb.integration.ShellAssertion;
import com.reajason.javaweb.memshell.ShellTool;
import com.reajason.javaweb.memshell.ShellType;
import com.reajason.javaweb.packer.Packers;
import lombok.extern.slf4j.Slf4j;
import net.bytebuddy.jar.asm.Opcodes;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 验证 Undertow 注入器在非请求线程上仍能拿到 ServletContext。
 * 应用通过 /b64/async 在新建线程里实例化注入器，该线程没有
 * {@code ServletRequestContext.current()} 可读。
 *
 * @author ReaJason
 * @since 2026/12/8
 */
@Testcontainers
@Slf4j
public class SpringBoot2UndertowAsyncContainerTest {

    @Container
    public static final GenericContainer<?> container = new GenericContainer<>("eclipse-temurin:8u472-b08-jdk")
            .withCopyFileToContainer(ContainerTool.springBoot2UndertowJarFile, "/app/app.jar")
            .withCommand("java -jar /app/app.jar")
            .waitingFor(Wait.forHttp("/test"))
            .withExposedPorts(8080);

    private static String getUrl() {
        String url = ContainerTool.getRootUrl(container, 8080);
        log.info("container started, app url is : {}", url);
        return url;
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            ShellType.SERVLET,
            ShellType.FILTER,
            ShellType.LISTENER,
            ShellType.WEBSOCKET,
            ShellType.RAW_WEBSOCKET
    })
    void testInjectFromAsyncThread(String shellType) {
        ShellAssertion.asyncThreadInjectIsOk(getUrl(), Server.Undertow, shellType,
                ShellTool.Command, Opcodes.V1_8, Packers.DefaultBase64, container);
    }

    @AfterAll
    static void tearDown() {
        log.info(container.getLogs());
    }
}
