package com.reajason.javaweb.vul.springboot3.controller;

import com.reajason.javaweb.vul.springboot3.ClassDefiner;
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
public class Base64ClassLoaderController {

    @PostMapping
    public String base64ClassLoader(@RequestParam(value = "data", required = false) String data,
                                    @RequestBody(required = false) String body)
            throws InstantiationException, IllegalAccessException {
        byte[] bytes = Base64.getDecoder().decode(data == null ? body : data);
        Object o = ClassDefiner.defineClass(bytes).newInstance();
        return o.toString();
    }

    /**
     * 在新建线程里定义并实例化类，用于验证注入器在非请求线程上仍能取得 WebApplicationContext。
     * 新线程默认继承请求线程的 TCCL，但不会继承 RequestContextHolder。
     */
    @PostMapping("/async")
    public String asyncBase64ClassLoader(@RequestParam(value = "data", required = false) String data,
                                         @RequestBody(required = false) String body) throws Exception {
        byte[] bytes = Base64.getDecoder().decode(data == null ? body : data);
        String[] result = new String[1];
        Throwable[] error = new Throwable[1];
        Thread thread = new Thread(() -> {
            try {
                result[0] = ClassDefiner.defineClass(bytes).newInstance().toString();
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
}