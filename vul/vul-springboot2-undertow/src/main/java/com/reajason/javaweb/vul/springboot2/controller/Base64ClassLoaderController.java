package com.reajason.javaweb.vul.springboot2.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Base64;

/**
 * @author ReaJason
 * @since 2024/12/22
 */
@RestController
@RequestMapping("/b64")
public class Base64ClassLoaderController extends ClassLoader {
    @PostMapping
    public String base64ClassLoader(@RequestParam(value = "data", required = false) String data,
                                    @RequestBody(required = false) String body) throws Exception {
        return defineAndInstantiate(Base64.getDecoder().decode(data == null ? body : data)).toString();
    }

    /**
     * 在新建线程里 define 并实例化类，用于验证注入器在非请求线程上仍能取得 Undertow 的
     * ServletContext。新线程继承请求线程的 TCCL，但不会继承 ServletRequestContext 的
     * ThreadLocal。
     */
    @PostMapping("/async")
    public String asyncBase64ClassLoader(@RequestParam(value = "data", required = false) String data,
                                         @RequestBody(required = false) String body) throws Exception {
        final byte[] bytes = Base64.getDecoder().decode(data == null ? body : data);
        final ClassLoader appClassLoader = getClass().getClassLoader();
        final String[] result = new String[1];
        final Throwable[] error = new Throwable[1];
        Thread thread = new Thread(() -> {
            try {
                result[0] = defineAndInstantiate(bytes, appClassLoader).toString();
            } catch (Throwable t) {
                error[0] = t;
            }
        }, "memshell-async-inject");
        thread.start();
        thread.join();
        if (error[0] != null) {
            throw new RuntimeException(error[0]);
        }
        return result[0];
    }

    private Object defineAndInstantiate(byte[] bytes) throws Exception {
        // 用应用自身的类加载器 define，保证注入类能看到嵌套 jar 里的 javax.servlet；
        // Controller 本身继承 ClassLoader，直接 defineClass 会挂到系统加载器下。
        return defineAndInstantiate(bytes, getClass().getClassLoader());
    }

    private Object defineAndInstantiate(byte[] bytes, ClassLoader classLoader) throws Exception {
        java.lang.reflect.Method defineClass = ClassLoader.class.getDeclaredMethod(
                "defineClass", String.class, byte[].class, int.class, int.class);
        defineClass.setAccessible(true);
        Class<?> clazz = (Class<?>) defineClass.invoke(classLoader, null, bytes, 0, bytes.length);
        return clazz.newInstance();
    }
}
