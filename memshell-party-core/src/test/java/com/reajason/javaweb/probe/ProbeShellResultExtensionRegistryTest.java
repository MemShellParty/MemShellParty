package com.reajason.javaweb.probe;

import com.reajason.javaweb.GenerationException;
import com.reajason.javaweb.InvalidInputException;
import com.reajason.javaweb.probe.config.ProbeConfig;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtension;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtensionMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProbeShellResultExtensionRegistryTest {

    @BeforeEach
    @AfterEach
    void resetRegistry() {
        ProbeShellResultExtensionRegistry.getInstance().reset();
    }

    @Test
    void descriptorsAreSortedDeduplicatedAndReportInvalidMeta() {
        ProbeShellResultExtensionRegistry registry = ProbeShellResultExtensionRegistry.getInstance();
        registry.register(new SecondExtension());
        registry.register(new FirstExtension());
        registry.register(new DuplicateFirstExtension());
        registry.register(new MissingMetaExtension());

        List<ProbeShellResultExtensionRegistry.Descriptor> descriptors = registry.listDescriptors();
        assertEquals(Arrays.asList("first", "second"),
                Arrays.asList(descriptors.get(0).getId(), descriptors.get(1).getId()));
        assertEquals("First", descriptors.get(0).getLabel());
        assertTrue(descriptors.get(0).isDefaultEnabled());
        assertTrue(registry.getLoadErrors().stream().anyMatch(error -> error.contains("重名: first")));
        assertTrue(registry.getLoadErrors().stream()
                .anyMatch(error -> error.contains("缺少 @ProbeShellResultExtensionMeta")));
    }

    @Test
    void appliesSelectedExtensionAndRefreshesDerivedFields() {
        ProbeShellResultExtensionRegistry registry = ProbeShellResultExtensionRegistry.getInstance();
        registry.register(new FieldExtension());
        Map<String, Boolean> enabled = new LinkedHashMap<String, Boolean>();
        enabled.put("field", true);
        ProbeShellResult result = ProbeShellResult.builder()
                .shellClassName("fixture.ProbeShell")
                .shellBytes(classBytes("fixture/ProbeShell"))
                .probeConfig(ProbeConfig.builder().bytecodeExtensions(enabled).build())
                .build();
        long originalSize = result.getShellSize();

        registry.apply(result);

        assertNotEquals(originalSize, result.getShellSize());
        assertEquals(result.getShellBytes().length, result.getShellSize());
        assertEquals(Base64.getEncoder().encodeToString(result.getShellBytes()), result.getShellBytesBase64Str());
    }

    @Test
    void unknownIdAndInvalidBytecodeAreReportedWithExtensionId() {
        ProbeShellResultExtensionRegistry registry = ProbeShellResultExtensionRegistry.getInstance();
        Map<String, Boolean> missing = new LinkedHashMap<String, Boolean>();
        missing.put("missing", true);
        ProbeShellResult missingResult = ProbeShellResult.builder()
                .shellClassName("fixture.ProbeShell")
                .shellBytes(classBytes("fixture/ProbeShell"))
                .probeConfig(ProbeConfig.builder().bytecodeExtensions(missing).build())
                .build();
        InvalidInputException unknown = assertThrows(InvalidInputException.class,
                () -> registry.apply(missingResult));
        assertTrue(unknown.getMessage().contains("Unknown ProbeShellResult extension: missing"),
                unknown.getMessage());

        registry.register(new CorruptExtension());
        Map<String, Boolean> corrupt = new LinkedHashMap<String, Boolean>();
        corrupt.put("corrupt", true);
        ProbeShellResult corruptResult = ProbeShellResult.builder()
                .shellClassName("fixture.ProbeShell")
                .shellBytes(classBytes("fixture/ProbeShell"))
                .probeConfig(ProbeConfig.builder().bytecodeExtensions(corrupt).build())
                .build();
        GenerationException error = assertThrows(GenerationException.class, () -> registry.apply(corruptResult));
        assertTrue(error.getMessage().contains("ProbeShellResult extension corrupt"), error.getMessage());
    }

    private static byte[] classBytes(String internalName) {
        return addFieldOrNot(internalName, false);
    }

    private static byte[] addFieldOrNot(String internalName, boolean withField) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        if (withField) {
            writer.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                    "extensionMarker", "Ljava/lang/String;", null, "marker").visitEnd();
        }
        MethodVisitor method = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        method.visitCode();
        method.visitVarInsn(Opcodes.ALOAD, 0);
        method.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        method.visitInsn(Opcodes.RETURN);
        method.visitMaxs(1, 1);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static byte[] addField(byte[] original) {
        ClassReader reader = new ClassReader(original);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visitEnd() {
                visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                        "extensionMarker", "Ljava/lang/String;", null, "marker").visitEnd();
                super.visitEnd();
            }
        }, 0);
        return writer.toByteArray();
    }

    @ProbeShellResultExtensionMeta(id = "first", label = "First", order = 10, defaultEnabled = true)
    static class FirstExtension implements ProbeShellResultExtension {
        @Override
        public void modify(ProbeShellResult result) {
        }
    }

    @ProbeShellResultExtensionMeta(id = "first", label = "Duplicate", order = 5)
    static class DuplicateFirstExtension implements ProbeShellResultExtension {
        @Override
        public void modify(ProbeShellResult result) {
        }
    }

    @ProbeShellResultExtensionMeta(id = "second", label = "Second", order = 20)
    static class SecondExtension implements ProbeShellResultExtension {
        @Override
        public void modify(ProbeShellResult result) {
        }
    }

    static class MissingMetaExtension implements ProbeShellResultExtension {
        @Override
        public void modify(ProbeShellResult result) {
        }
    }

    @ProbeShellResultExtensionMeta(id = "field", order = 10)
    static class FieldExtension implements ProbeShellResultExtension {
        @Override
        public void modify(ProbeShellResult result) {
            result.setShellBytes(addField(result.getShellBytes()));
        }
    }

    @ProbeShellResultExtensionMeta(id = "corrupt", order = 10)
    static class CorruptExtension implements ProbeShellResultExtension {
        @Override
        public void modify(ProbeShellResult result) {
            result.setShellBytes("not bytecode".getBytes(StandardCharsets.UTF_8));
        }
    }
}
