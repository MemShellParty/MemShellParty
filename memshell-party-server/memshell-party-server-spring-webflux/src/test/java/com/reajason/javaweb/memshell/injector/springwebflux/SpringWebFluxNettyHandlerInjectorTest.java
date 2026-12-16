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
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * NettyHandler 注入器靠两个匿名类兼容 reactor-netty 0.x：动态代理实现
 * {@code ChannelPipelineConfigurer}，以及包装 {@code ServerBootstrapAcceptor.childHandler}
 * 的 {@code ChannelInitializer}。生成器按类名重命名注入器时必须把这两个内部类一起产出，
 * 否则生成后的注入器在目标 JVM 上会 {@code NoClassDefFoundError}。
 *
 * @author ReaJason
 */
class SpringWebFluxNettyHandlerInjectorTest {

    private static final String INJECTOR_CLASS_NAME = "test.GeneratedNettyHandlerInjector";

    @Test
    void generatesAnonymousClasses() {
        Map<String, byte[]> innerClasses = newInjectorGenerator().getInnerClassBytes();

        assertTrue(innerClasses.containsKey(INJECTOR_CLASS_NAME + "$1"), "InvocationHandler 匿名类缺失");
        assertTrue(innerClasses.containsKey(INJECTOR_CLASS_NAME + "$2"), "ChannelInitializer 匿名类缺失");
    }

    /**
     * 混淆按方法名白名单保留重写关系；匿名类的 {@code invoke} / {@code initChannel} 一旦被改名，
     * 动态代理和 Netty 的回调都会失效，这里直接加载混淆后的字节码验证。
     */
    @Test
    void obfuscatedAnonymousClassesKeepOverrides() throws Exception {
        InjectorGenerator generator = newInjectorGenerator();
        byte[] injectorBytes = generator.generate();
        Map<String, byte[]> innerClasses = generator.getInnerClassBytes();

        byte[] obfuscatedInjector = ClassObfuscation.obfuscate(
                injectorBytes, INJECTOR_CLASS_NAME, 52, ObfuscationTarget.INJECTOR,
                ObfuscationConfig.enabled(), MethodContracts.INJECTOR_COMMON, innerClasses, false);

        Map<String, byte[]> obfuscatedInnerClasses = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> entry : innerClasses.entrySet()) {
            Map<String, byte[]> relatedClasses = new LinkedHashMap<>(innerClasses);
            relatedClasses.remove(entry.getKey());
            relatedClasses.put("injector", injectorBytes);
            obfuscatedInnerClasses.put(entry.getKey(), ClassObfuscation.obfuscate(
                    entry.getValue(), entry.getKey(), 52, ObfuscationTarget.INJECTOR,
                    ObfuscationConfig.enabled(), MethodContracts.CONSERVATIVE, relatedClasses, false));
        }

        ClassLoader loader = new ByteArrayClassLoader(getClass().getClassLoader(),
                obfuscatedInjector, obfuscatedInnerClasses);

        Class<?> injectorClass = loader.loadClass(INJECTOR_CLASS_NAME);
        Method onChannelInit = injectorClass.getDeclaredMethod(
                "onChannelInit", Object.class, Channel.class, SocketAddress.class);
        assertNotNull(onChannelInit);

        Class<?> invocationHandler = loader.loadClass(INJECTOR_CLASS_NAME + "$1");
        assertTrue(InvocationHandler.class.isAssignableFrom(invocationHandler));
        assertNotNull(invocationHandler.getDeclaredMethod(
                "invoke", Object.class, Method.class, Object[].class));

        Class<?> channelInitializer = loader.loadClass(INJECTOR_CLASS_NAME + "$2");
        assertTrue(ChannelInitializer.class.isAssignableFrom(channelInitializer));
        assertNotNull(channelInitializer.getDeclaredMethod("initChannel", Channel.class));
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
        private final Map<String, byte[]> innerClasses;

        private ByteArrayClassLoader(ClassLoader parent, byte[] injectorBytes, Map<String, byte[]> innerClasses) {
            super(parent);
            this.injectorBytes = injectorBytes;
            this.innerClasses = innerClasses;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            if (name.equals(INJECTOR_CLASS_NAME)) {
                return defineClass(name, injectorBytes, 0, injectorBytes.length);
            }
            byte[] bytes = innerClasses.get(name);
            if (bytes != null) {
                return defineClass(name, bytes, 0, bytes.length);
            }
            throw new ClassNotFoundException(name);
        }
    }
}
