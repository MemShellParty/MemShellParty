package org.apache.tomcat.util.threads;

import java.util.concurrent.CountDownLatch;

/**
 * 测试桩：模拟只把 tomcat-util 的 TaskQueue 当线程池用的应用，
 * 让空闲 worker 栈停在 TaskQueue 上，验证 ServerProbe 不会因此误报 Tomcat。
 *
 * @author ReaJason
 */
public class TaskQueue {

    public static void take(CountDownLatch entered, CountDownLatch parked) throws InterruptedException {
        entered.countDown();
        parked.await();
    }
}
