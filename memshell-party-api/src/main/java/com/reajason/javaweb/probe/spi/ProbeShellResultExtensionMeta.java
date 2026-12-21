package com.reajason.javaweb.probe.spi;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Metadata annotation for {@link ProbeShellResultExtension} implementations.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Documented
public @interface ProbeShellResultExtensionMeta {
    /**
     * Unique extension identifier. Also used as the checkbox key in ProbeConfig.bytecodeExtensions.
     */
    String id();

    /**
     * Display label shown next to the checkbox. Falls back to {@link #id()} when blank.
     */
    String label() default "";

    /**
     * Optional description shown as a tooltip.
     */
    String description() default "";

    /**
     * Execution order. Lower values run first.
     */
    int order() default 1000;

    /**
     * Whether the checkbox is checked by default.
     */
    boolean defaultEnabled() default false;
}
