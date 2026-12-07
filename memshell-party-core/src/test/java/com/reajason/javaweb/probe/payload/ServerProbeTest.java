package com.reajason.javaweb.probe.payload;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author ReaJason
 */
class ServerProbeTest {

    @Test
    void shouldDetectUnknownInPlainJvm() {
        assertEquals("Unknown", ServerProbe.exit(null));
    }

    @Test
    void shouldPrefixSpringWebMvcWhenDispatcherServletOnStack() {
        String detected = org.springframework.web.servlet.DispatcherServlet.detect();
        assertTrue(detected.startsWith("SpringWebMvc,"), "detected: " + detected);
    }

    @Test
    void shouldPrefixStruts2WhenStrutsFilterOnStack() {
        String detected = org.apache.struts2.dispatcher.filter.StrutsPrepareAndExecuteFilter.detect();
        assertEquals("Struts2,Unknown", detected);
    }

    @Test
    void shouldPrefixBothFrameworksWhenBothOnStack() {
        String detected = org.apache.struts2.dispatcher.filter.StrutsPrepareAndExecuteFilter.detectWithSpringMvc();
        assertEquals("SpringWebMvc,Struts2,Unknown", detected);
    }

    @Test
    void shouldDetectEmbeddedTomcatWhenCoyoteAdapterOnStack() {
        assertEquals("Tomcat", org.apache.catalina.connector.CoyoteAdapter.detect());
    }

    /**
     * 回归：只把 tomcat-util 的 TaskQueue 当线程池用时（例如 Play 的阻塞调度器），
     * 空闲 worker 栈上的 TaskQueue 不能让 ServerProbe 误报 Tomcat。
     */
    @Test
    void shouldNotDetectTomcatWhenOnlyTomcatUtilTaskQueueOnStack() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch parked = new CountDownLatch(1);
        Thread worker = new Thread(() -> {
            try {
                org.apache.tomcat.util.threads.TaskQueue.take(entered, parked);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "idle-tomcat-util-worker");
        worker.start();
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS), "worker did not reach TaskQueue.take");
            assertEquals("Unknown", ServerProbe.exit(null));
        } finally {
            parked.countDown();
            worker.join(5_000);
        }
    }
}
