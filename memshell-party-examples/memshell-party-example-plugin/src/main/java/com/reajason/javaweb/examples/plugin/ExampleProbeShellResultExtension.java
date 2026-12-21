package com.reajason.javaweb.examples.plugin;

import com.reajason.javaweb.probe.ProbeShellResult;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtension;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtensionMeta;
import org.kohsuke.MetaInfServices;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;

/**
 * 向最终探测马字节码追加一个标记字段，演示结果级字节码扩展。
 */
@MetaInfServices(ProbeShellResultExtension.class)
@ProbeShellResultExtensionMeta(
        id = ExampleProbeShellResultExtension.ID,
        label = "示例：探测马标记字段",
        description = "向生成的探测马类追加 exampleExtensionMarker 静态字段",
        order = 1000,
        defaultEnabled = false)
public class ExampleProbeShellResultExtension implements ProbeShellResultExtension {
    public static final String ID = "example-probe-marker";
    private static final String MARKER_FIELD = "exampleExtensionMarker";

    @Override
    public void modify(ProbeShellResult result) {
        result.setShellBytes(addMarkerField(result.getShellBytes()));
    }

    private static byte[] addMarkerField(byte[] original) {
        ClassReader reader = new ClassReader(original);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            private boolean markerExists;

            @Override
            public FieldVisitor visitField(int access, String name, String descriptor,
                                           String signature, Object value) {
                if (MARKER_FIELD.equals(name)) {
                    markerExists = true;
                }
                return super.visitField(access, name, descriptor, signature, value);
            }

            @Override
            public void visitEnd() {
                if (!markerExists) {
                    visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL
                                    | Opcodes.ACC_SYNTHETIC,
                            MARKER_FIELD, "Ljava/lang/String;", null, "example-plugin").visitEnd();
                }
                super.visitEnd();
            }
        }, 0);
        return writer.toByteArray();
    }
}
