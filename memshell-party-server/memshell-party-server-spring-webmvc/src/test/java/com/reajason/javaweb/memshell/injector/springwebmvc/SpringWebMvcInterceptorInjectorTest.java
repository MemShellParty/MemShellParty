package com.reajason.javaweb.memshell.injector.springwebmvc;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;

class SpringWebMvcInterceptorInjectorTest {

    @AfterEach
    void clearRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void selectsMvcParentWhenCurrentServletContextHasNoHandlerMapping() throws Exception {
        GenericApplicationContext parent = new GenericApplicationContext();
        parent.registerBean("requestMappingHandlerMapping", HandlerMapping.class);
        parent.refresh();
        GenericApplicationContext child = new GenericApplicationContext();
        child.setParent(parent);
        child.refresh();

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute("org.springframework.web.servlet.DispatcherServlet.CONTEXT", child);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        SpringWebMvcInterceptorInjector injector = newInjector();
        Object context = assertDoesNotThrow(injector::getContext);

        assertSame(parent, context);
        Object interceptor = new Object();
        assertDoesNotThrow(() -> injector.inject(context, interceptor));
        assertSame(interceptor, parent.getBean(HandlerMapping.class).getInterceptors().get(0));
    }

    @Test
    void findsHandlerMappingWithCustomBeanName() throws Exception {
        GenericApplicationContext context = new GenericApplicationContext();
        context.registerBean("customHandlerMapping", HandlerMapping.class);
        context.refresh();

        SpringWebMvcInterceptorInjector injector = newInjector();
        Object interceptor = new Object();

        assertDoesNotThrow(() -> injector.inject(context, interceptor));
        assertSame(interceptor, context.getBean(HandlerMapping.class).getInterceptors().get(0));
    }

    private SpringWebMvcInterceptorInjector newInjector() throws Exception {
        Constructor<SpringWebMvcInterceptorInjector> constructor =
                SpringWebMvcInterceptorInjector.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    public static class HandlerMapping extends RequestMappingHandlerMapping {
        public HandlerMapping() throws Exception {
            Field interceptors = org.springframework.web.servlet.handler.AbstractHandlerMapping.class.getDeclaredField("adaptedInterceptors");
            interceptors.setAccessible(true);
            interceptors.set(this, new ArrayList<Object>());
        }

        @SuppressWarnings("unchecked")
        java.util.List<Object> getInterceptors() {
            try {
                Field field = org.springframework.web.servlet.handler.AbstractHandlerMapping.class
                        .getDeclaredField("adaptedInterceptors");
                field.setAccessible(true);
                return (java.util.List<Object>) field.get(this);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
