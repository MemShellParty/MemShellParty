package com.reajason.javaweb.memshell;

import com.reajason.javaweb.InvalidInputException;
import com.reajason.javaweb.Server;
import com.reajason.javaweb.memshell.config.InjectorConfig;
import com.reajason.javaweb.memshell.config.ShellConfig;
import com.reajason.javaweb.memshell.shelltool.godzilla.GodzillaConfig;
import com.reajason.javaweb.memshell.spi.MemShellResultExtension;
import com.reajason.javaweb.memshell.spi.MemShellResultExtensionMeta;
import com.reajason.javaweb.probe.ProbeContent;
import com.reajason.javaweb.probe.ProbeMethod;
import com.reajason.javaweb.probe.ProbeShellGenerator;
import com.reajason.javaweb.probe.ProbeShellResult;
import com.reajason.javaweb.probe.ProbeShellResultExtensionRegistry;
import com.reajason.javaweb.probe.config.ProbeConfig;
import com.reajason.javaweb.probe.config.ResponseConfig;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtension;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtensionMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResultExtensionGeneratorTest {

    private static volatile String observedInjectorClassName;
    private static volatile String observedProbeClassName;

    @BeforeEach
    @AfterEach
    void resetRegistries() {
        observedInjectorClassName = null;
        observedProbeClassName = null;
        MemShellResultExtensionRegistry.getInstance().reset();
        ProbeShellResultExtensionRegistry.getInstance().reset();
    }

    @Test
    void memShellExtensionModifiesFinalInjectorAndRefreshesDerivedFields() {
        MemShellResultExtensionRegistry.getInstance().register(new InjectorMarkerExtension());
        ShellConfig shellConfig = ShellConfig.builder()
                .server(Server.Tomcat)
                .shellTool(ShellTool.Godzilla)
                .shellType(ShellType.FILTER)
                .bytecodeExtensions(Collections.singletonMap("test-injector-marker", true))
                .build();
        GodzillaConfig toolConfig = GodzillaConfig.builder()
                .pass("pass")
                .key("key")
                .headerName("User-Agent")
                .headerValue("test")
                .build();

        MemShellResult result = new MemShellGenerator().generate(
                shellConfig, InjectorConfig.builder().build(), toolConfig);

        assertEquals(result.getInjectorClassName(), observedInjectorClassName);
        assertTrue(new String(result.getInjectorBytes(), StandardCharsets.ISO_8859_1)
                .contains("testInjectorMarker"));
        assertEquals(result.getInjectorBytes().length, result.getInjectorSize());
        assertEquals(Base64.getEncoder().encodeToString(result.getInjectorBytes()),
                result.getInjectorBytesBase64Str());
        assertEquals(shellConfig, result.getShellConfig());
    }

    @Test
    void memShellGeneratorRejectsUnknownExtensionId() {
        ShellConfig shellConfig = ShellConfig.builder()
                .server(Server.Tomcat)
                .shellTool(ShellTool.Godzilla)
                .shellType(ShellType.FILTER)
                .bytecodeExtensions(Collections.singletonMap("no-such-extension", true))
                .build();
        GodzillaConfig toolConfig = GodzillaConfig.builder()
                .pass("pass")
                .key("key")
                .headerName("User-Agent")
                .headerValue("test")
                .build();
        assertThrows(InvalidInputException.class, () -> new MemShellGenerator().generate(
                shellConfig, InjectorConfig.builder().build(), toolConfig));
    }

    @Test
    void probeExtensionModifiesFinalProbeShellAndRefreshesDerivedFields() {
        ProbeShellResultExtensionRegistry.getInstance().register(new ProbeMarkerExtension());
        ProbeConfig probeConfig = ProbeConfig.builder()
                .probeMethod(ProbeMethod.ResponseBody)
                .probeContent(ProbeContent.Command)
                .bytecodeExtensions(Collections.singletonMap("test-probe-marker", true))
                .build();
        ResponseConfig responseConfig = ResponseConfig.builder()
                .server(Server.Tomcat)
                .reqParamName("cmd")
                .build();

        ProbeShellResult result = ProbeShellGenerator.generate(probeConfig, responseConfig);

        assertEquals(result.getShellClassName(), observedProbeClassName);
        assertTrue(new String(result.getShellBytes(), StandardCharsets.ISO_8859_1)
                .contains("testProbeMarker"));
        assertEquals(result.getShellBytes().length, result.getShellSize());
        assertEquals(Base64.getEncoder().encodeToString(result.getShellBytes()),
                result.getShellBytesBase64Str());
    }

    @Test
    void probeGeneratorRejectsUnknownExtensionId() {
        ProbeConfig probeConfig = ProbeConfig.builder()
                .probeMethod(ProbeMethod.ResponseBody)
                .probeContent(ProbeContent.Command)
                .bytecodeExtensions(Collections.singletonMap("no-such-probe-extension", true))
                .build();
        ResponseConfig responseConfig = ResponseConfig.builder()
                .server(Server.Tomcat)
                .reqParamName("cmd")
                .build();
        assertThrows(InvalidInputException.class,
                () -> ProbeShellGenerator.generate(probeConfig, responseConfig));
    }

    @MemShellResultExtensionMeta(id = "test-injector-marker", label = "Test", order = 10)
    static class InjectorMarkerExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
            observedInjectorClassName = result.getInjectorClassName();
            result.setInjectorBytes(addField(result.getInjectorBytes(), "testInjectorMarker"));
        }
    }

    @ProbeShellResultExtensionMeta(id = "test-probe-marker", label = "Test", order = 10)
    static class ProbeMarkerExtension implements ProbeShellResultExtension {
        @Override
        public void modify(ProbeShellResult result) {
            observedProbeClassName = result.getShellClassName();
            result.setShellBytes(addField(result.getShellBytes(), "testProbeMarker"));
        }
    }

    private static byte[] addField(byte[] original, String fieldName) {
        ClassReader reader = new ClassReader(original);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visitEnd() {
                visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                        fieldName, "Ljava/lang/String;", null, "test").visitEnd();
                super.visitEnd();
            }
        }, 0);
        return writer.toByteArray();
    }
}
