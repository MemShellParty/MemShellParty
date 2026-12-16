package com.reajason.javaweb.memshell.injector.springwebflux;

import com.reajason.javaweb.Server;
import com.reajason.javaweb.memshell.ShellType;
import com.reajason.javaweb.memshell.config.InjectorConfig;
import com.reajason.javaweb.memshell.config.ObfuscationConfig;
import com.reajason.javaweb.memshell.config.ShellConfig;
import com.reajason.javaweb.memshell.generator.InjectorGenerator;
import com.reajason.javaweb.memshell.obfuscation.ClassObfuscation;
import com.reajason.javaweb.memshell.obfuscation.MethodContracts;
import com.reajason.javaweb.memshell.obfuscation.ObfuscationTarget;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.net.SocketAddress;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * NettyHandler 注入器必须保持单类形态：DefaultBase64 / defineClass 这类一次只投递一个类的
 * packer 无法携带匿名内部类。代理处理器改为注入器自身实现 {@link InvocationHandler}，
 * 0.x 的 childHandler 包装也直接复用注入器（继承 {@link ChannelInitializer}），
 * 因此生成器不应再产出伴随类，混淆也不能把容器回调改名。
 *
 * @author ReaJason
 */
class SpringWebFluxNettyHandlerInjectorTest {

    private static final String INJECTOR_CLASS_NAME = "test.GeneratedNettyHandlerInjector";

    @Test
    void generatesSingleClass() {
        Map<String, byte[]> innerClasses = newInjectorGenerator().getInnerClassBytes();

        assertTrue(innerClasses.isEmpty(), "注入器不能依赖伴随类，单类 packer 无法投递: " + innerClasses.keySet());
    }

    /**
     * 混淆按方法名白名单保留重写关系；{@code invoke} / {@code initChannel} / {@code onChannelInit}
     * 一旦被改名，动态代理、Netty 回调和 reactor-netty 的挂载都会失效，这里直接加载混淆后的
     * 字节码验证。
     */
    @Test
    void obfuscatedInjectorKeepsContainerCallbacks() throws Exception {
        InjectorGenerator generator = newInjectorGenerator();
        byte[] obfuscatedInjector = ClassObfuscation.obfuscate(
                generator.generate(), INJECTOR_CLASS_NAME, 52, ObfuscationTarget.INJECTOR,
                ObfuscationConfig.enabled(), MethodContracts.INJECTOR_COMMON, Collections.emptyMap(), false);

        Class<?> injectorClass = new ByteArrayClassLoader(getClass().getClassLoader(), obfuscatedInjector)
                .loadClass(INJECTOR_CLASS_NAME);

        assertTrue(InvocationHandler.class.isAssignableFrom(injectorClass));
        assertTrue(ChannelInitializer.class.isAssignableFrom(injectorClass));
        assertNotNull(injectorClass.getDeclaredMethod(
                "onChannelInit", Object.class, Channel.class, SocketAddress.class));
        assertNotNull(injectorClass.getDeclaredMethod(
                "invoke", Object.class, Method.class, Object[].class));
        assertNotNull(injectorClass.getDeclaredMethod("initChannel", Channel.class));
    }

    private static InjectorGenerator newInjectorGenerator() {
        InjectorConfig injectorConfig = InjectorConfig.builder()
                .shellClassBytes("hello".getBytes())
                .shellClassName("hello")
                .injectorClassName(INJECTOR_CLASS_NAME)
                .injectorTemplateClassName(SpringWebFluxNettyHandlerInjector.class.getName())
                .injectorTemplateClassLoader(SpringWebFluxNettyHandlerInjector.class.getClassLoader())
                .build();
        return new InjectorGenerator(ShellConfig.builder()
                .server(Server.SpringWebFlux)
                .shellType(ShellType.NETTY_HANDLER)
                .build(), injectorConfig);
    }

    private static final class ByteArrayClassLoader extends ClassLoader {
        private final byte[] injectorBytes;

        private ByteArrayClassLoader(ClassLoader parent, byte[] injectorBytes) {
            super(parent);
            this.injectorBytes = injectorBytes;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            if (name.equals(INJECTOR_CLASS_NAME)) {
                return defineClass(name, injectorBytes, 0, injectorBytes.length);
            }
            throw new ClassNotFoundException(name);
        }
    }
}
