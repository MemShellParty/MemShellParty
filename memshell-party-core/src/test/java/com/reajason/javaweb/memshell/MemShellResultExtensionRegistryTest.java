package com.reajason.javaweb.memshell;

import com.reajason.javaweb.GenerationException;
import com.reajason.javaweb.InvalidInputException;
import com.reajason.javaweb.memshell.config.ShellConfig;
import com.reajason.javaweb.memshell.spi.MemShellResultExtension;
import com.reajason.javaweb.memshell.spi.MemShellResultExtensionMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemShellResultExtensionRegistryTest {

    private static final List<String> CALLS = new ArrayList<String>();

    @BeforeEach
    @AfterEach
    void resetRegistry() {
        CALLS.clear();
        MemShellResultExtensionRegistry.getInstance().reset();
    }

    @Test
    void descriptorsAreDeduplicatedAndSortedByOrderThenId() {
        MemShellResultExtensionRegistry registry = MemShellResultExtensionRegistry.getInstance();
        registry.register(new LateExtension());
        registry.register(new ZetaExtension());
        registry.register(new AlphaExtension());
        registry.register(new DuplicateAlphaExtension());
        registry.register(new MissingMetaExtension());

        List<MemShellResultExtensionRegistry.Descriptor> descriptors = registry.listDescriptors();
        assertEquals(Arrays.asList("alpha", "zeta", "late"),
                Arrays.asList(descriptors.get(0).getId(), descriptors.get(1).getId(), descriptors.get(2).getId()));
        assertEquals("Alpha Label", descriptors.get(0).getLabel());
        assertEquals(10, descriptors.get(0).getOrder());
        assertFalse(descriptors.get(0).isDefaultEnabled());
        assertTrue(registry.getLoadErrors().stream().anyMatch(error -> error.contains("重名: alpha")));
        assertTrue(registry.getLoadErrors().stream().anyMatch(error -> error.contains("缺少 @MemShellResultExtensionMeta")));
    }

    @Test
    void appliesSelectedExtensionsInOrderAndRefreshesDerivedFields() {
        MemShellResultExtensionRegistry registry = MemShellResultExtensionRegistry.getInstance();
        registry.register(new SecondExtension());
        registry.register(new FirstFieldExtension());
        registry.register(new DisabledExtension());

        byte[] shellBytes = classBytes("fixture/SampleShell", false);
        byte[] injectorBytes = classBytes("fixture/SampleInjector", false);
        Map<String, Boolean> enabled = new LinkedHashMap<String, Boolean>();
        enabled.put("first", true);
        enabled.put("second", true);
        enabled.put("disabled", false);
        MemShellResult result = MemShellResult.builder()
                .shellClassName("fixture.SampleShell")
                .shellBytes(shellBytes)
                .injectorClassName("fixture.SampleInjector")
                .injectorBytes(injectorBytes)
                .shellConfig(ShellConfig.builder().bytecodeExtensions(enabled).build())
                .build();
        long originalSize = result.getShellSize();

        registry.apply(result);

        assertEquals(Arrays.asList("first", "second"), CALLS);
        assertNotEquals(originalSize, result.getShellSize());
        assertEquals(result.getShellBytes().length, result.getShellSize());
        assertEquals(Base64.getEncoder().encodeToString(result.getShellBytes()), result.getShellBytesBase64Str());
        assertEquals(injectorBytes.length, result.getInjectorSize());
    }

    @Test
    void unknownExtensionIdIsRejected() {
        Map<String, Boolean> enabled = new LinkedHashMap<String, Boolean>();
        enabled.put("missing", true);
        MemShellResult result = validResult(enabled);

        InvalidInputException error = assertThrows(InvalidInputException.class,
                () -> MemShellResultExtensionRegistry.getInstance().apply(result));
        assertTrue(error.getMessage().contains("Unknown MemShellResult extension: missing"), error.getMessage());
    }

    @Test
    void invalidBytecodeAndFailuresAreWrappedWithExtensionId() {
        MemShellResultExtensionRegistry registry = MemShellResultExtensionRegistry.getInstance();
        registry.register(new CorruptExtension());
        Map<String, Boolean> corrupt = new LinkedHashMap<String, Boolean>();
        corrupt.put("corrupt", true);
        GenerationException corruptError = assertThrows(GenerationException.class,
                () -> registry.apply(validResult(corrupt)));
        assertTrue(corruptError.getMessage().contains("MemShellResult extension corrupt"),
                corruptError.getMessage());

        registry.reset();
        registry.register(new RenameExtension());
        Map<String, Boolean> rename = new LinkedHashMap<String, Boolean>();
        rename.put("rename", true);
        GenerationException renameError = assertThrows(GenerationException.class,
                () -> registry.apply(validResult(rename)));
        assertTrue(renameError.getMessage().contains("MemShellResult extension rename"),
                renameError.getMessage());
        assertTrue(renameError.getMessage().contains("changed shell class name"), renameError.getMessage());

        registry.reset();
        registry.register(new ThrowingExtension());
        Map<String, Boolean> throwing = new LinkedHashMap<String, Boolean>();
        throwing.put("thrower", true);
        GenerationException throwingError = assertThrows(GenerationException.class,
                () -> registry.apply(validResult(throwing)));
        assertTrue(throwingError.getMessage().contains("MemShellResult extension thrower failed"),
                throwingError.getMessage());
        assertTrue(throwingError.getMessage().contains("boom"), throwingError.getMessage());
    }

    private static MemShellResult validResult(Map<String, Boolean> enabled) {
        return MemShellResult.builder()
                .shellClassName("fixture.SampleShell")
                .shellBytes(classBytes("fixture/SampleShell", false))
                .injectorClassName("fixture.SampleInjector")
                .injectorBytes(classBytes("fixture/SampleInjector", false))
                .shellConfig(ShellConfig.builder().bytecodeExtensions(enabled).build())
                .build();
    }

    private static byte[] classBytes(String internalName, boolean withMarker) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        if (withMarker) {
            FieldVisitor field = writer.visitField(
                    Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                    "extensionMarker", "Ljava/lang/String;", null, "marker");
            field.visitEnd();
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

    private static byte[] addField(byte[] original, String internalName) {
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

    @MemShellResultExtensionMeta(id = "late", label = "Late", order = 30)
    static class LateExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
        }
    }

    @MemShellResultExtensionMeta(id = "zeta", label = "Zeta", order = 10)
    static class ZetaExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
        }
    }

    @MemShellResultExtensionMeta(id = "alpha", label = "Alpha Label", description = "desc", order = 10)
    static class AlphaExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
        }
    }

    @MemShellResultExtensionMeta(id = "alpha", label = "Duplicate", order = 5)
    static class DuplicateAlphaExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
        }
    }

    static class MissingMetaExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
        }
    }

    @MemShellResultExtensionMeta(id = "first", order = 10)
    static class FirstFieldExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
            CALLS.add("first");
            result.setShellBytes(addField(result.getShellBytes(), "fixture/SampleShell"));
        }
    }

    @MemShellResultExtensionMeta(id = "second", order = 20)
    static class SecondExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
            CALLS.add("second");
        }
    }

    @MemShellResultExtensionMeta(id = "disabled", order = 1)
    static class DisabledExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
            CALLS.add("disabled");
        }
    }

    @MemShellResultExtensionMeta(id = "corrupt", order = 1)
    static class CorruptExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
            result.setShellBytes("not bytecode".getBytes(StandardCharsets.UTF_8));
        }
    }

    @MemShellResultExtensionMeta(id = "rename", order = 1)
    static class RenameExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
            result.setShellBytes(classBytes("fixture/OtherShell", false));
        }
    }

    @MemShellResultExtensionMeta(id = "thrower", order = 1)
    static class ThrowingExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
            throw new IllegalStateException("boom");
        }
    }
}
