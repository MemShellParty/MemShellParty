package org.apache.catalina.connector;

import com.reajason.javaweb.probe.payload.ServerProbe;

/**
 * 测试桩：ServerProbe 用请求线程栈里的 CoyoteAdapter 识别嵌入式 Tomcat，
 * 借这个同名类把容器特征类名压进当前线程的调用栈。
 *
 * @author ReaJason
 */
public class CoyoteAdapter {

    public static String detect() {
        return ServerProbe.exit(null);
    }
}
