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
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static com.reajason.javaweb.integration.ContainerTool.jattachFile;
import static com.reajason.javaweb.integration.ContainerTool.springBoot3JarFile;
import static com.reajason.javaweb.integration.ContainerTool.springbootPid;

/**
 * 验证注入器在非请求线程上仍能拿到 WebApplicationContext 并注入 Interceptor。
 * 应用通过 /b64/async 在新建线程里实例化注入器，该线程没有 RequestContextHolder。
 *
 * @author ReaJason
 * @since 2026/12/8
 */
@Testcontainers
@Slf4j
public class SpringBoot3AsyncContainerTest {

    @Container
    public static final GenericContainer<?> container = new GenericContainer<>("eclipse-temurin:17.0.17_10-jdk")
            .withCopyFileToContainer(springBoot3JarFile, "/app/app.jar")
            .withCommand("java -jar /app/app.jar")
            .withCopyToContainer(jattachFile, "/jattach")
            .withCopyToContainer(springbootPid, "/fetch_pid.sh")
            .waitingFor(Wait.forHttp("/test"))
            .withExposedPorts(8080);

    private static String getUrl() {
        String url = ContainerTool.getRootUrl(container, 8080);
        log.info("container started, app url is : {}", url);
        return url;
    }

    @Test
    void testJakartaInterceptorInjectedFromAsyncThread() {
        ShellAssertion.asyncThreadInjectIsOk(getUrl(), Server.SpringWebMvc,
                ShellType.SPRING_WEBMVC_JAKARTA_INTERCEPTOR, ShellTool.Command,
                Opcodes.V17, Packers.DefaultBase64, container);
    }

    @AfterAll
    static void tearDown() {
        log.info(container.getLogs());
    }
}
