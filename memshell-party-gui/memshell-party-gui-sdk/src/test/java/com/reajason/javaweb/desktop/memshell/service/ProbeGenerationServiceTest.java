package com.reajason.javaweb.desktop.memshell.service;

import com.reajason.javaweb.desktop.memshell.model.DesktopProbeShellGenerateResult;
import com.reajason.javaweb.desktop.memshell.model.ProbeShellFormState;
import com.reajason.javaweb.desktop.memshell.model.SleepRuleFormState;
import com.reajason.javaweb.packer.PackerSupport;
import com.reajason.javaweb.packer.Packers;
import com.reajason.javaweb.probe.ProbeShellResult;
import com.reajason.javaweb.probe.ProbeShellResultExtensionRegistry;
import com.reajason.javaweb.probe.config.DnsLogConfig;
import com.reajason.javaweb.probe.config.ResponseConfig;
import com.reajason.javaweb.probe.config.SleepConfig;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtension;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtensionMeta;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ProbeGenerationServiceTest {

    private final ProbeGenerationService service = new ProbeGenerationService();

    private ProbeShellFormState baseState() {
        ProbeShellFormState s = new ProbeShellFormState();
        s.setPackingMethod(Packers.DefaultBase64);
        return s;
    }

    @Test
    void blankPackingMethodReturnsRawProbeBase64() {
        ProbeShellFormState s = baseState();
        s.setPackingMethod("");

        DesktopProbeShellGenerateResult result = service.generate(s);

        assertEquals("Base64", result.getPackMethod());
        assertEquals(result.getProbeShellResult().getShellBytesBase64Str(), result.getPackResult());
    }

    @Test
    void generatesResponseBodyCommandWithBase64() {
        ProbeShellFormState s = baseState();
        DesktopProbeShellGenerateResult result = service.generate(s);

        assertNotNull(result.getProbeShellResult());
        assertNotNull(result.getProbeShellResult().getShellBytesBase64Str());
        assertFalse(result.getProbeShellResult().getShellBytesBase64Str().isEmpty());
        assertTrue(result.getProbeShellResult().getShellSize() > 0);
        assertNotNull(result.getProbeShellResult().getShellClassName());
        assertEquals(Packers.DefaultBase64, result.getPackMethod());
        assertNotNull(result.getPackResult());
        assertFalse(result.getPackResult().isEmpty());

        ResponseConfig config = (ResponseConfig) result.getProbeShellResult().getProbeContentConfig();
        assertEquals("Tomcat", config.getServer());
        // 留空参数名 → 生成后回落到内置随机参数名
        assertNotNull(config.getReqParamName());
        assertFalse(config.getReqParamName().isEmpty());
        // ResponseBody 不使用响应头通道
        assertNull(config.getRespHeaderName());
    }

    @Test
    void explicitResponseBodyFieldsAreKept() {
        ProbeShellFormState s = baseState();
        s.setServer("Jetty");
        s.setReqParamName("input");
        s.setCommandTemplate("sh -c {command}");
        DesktopProbeShellGenerateResult result = service.generate(s);

        ResponseConfig config = (ResponseConfig) result.getProbeShellResult().getProbeContentConfig();
        assertEquals("Jetty", config.getServer());
        assertEquals("input", config.getReqParamName());
        assertEquals("sh -c {command}", config.getCommandTemplate());
    }

    @Test
    void generatesResponseHeaderProbeWithXPrefixedDefaultName() {
        ProbeShellFormState s = baseState();
        s.setProbeMethod("ResponseHeader");
        s.setProbeContent("Command");
        s.setServer("Tomcat");
        DesktopProbeShellGenerateResult result = service.generate(s);

        ResponseConfig config = (ResponseConfig) result.getProbeShellResult().getProbeContentConfig();
        assertNotNull(config.getRespHeaderName());
        assertTrue(config.getRespHeaderName().startsWith("X-"), config.getRespHeaderName());
    }

    @Test
    void explicitResponseHeaderNameIsKept() {
        ProbeShellFormState s = baseState();
        s.setProbeMethod("ResponseHeader");
        s.setProbeContent("Command");
        s.setServer("Tomcat");
        s.setRespHeaderName("X-Result");
        DesktopProbeShellGenerateResult result = service.generate(s);

        ResponseConfig config = (ResponseConfig) result.getProbeShellResult().getProbeContentConfig();
        assertEquals("X-Result", config.getRespHeaderName());
    }

    @Test
    void generatesDnsLogProbe() {
        ProbeShellFormState s = baseState();
        s.setProbeMethod("DNSLog");
        s.setProbeContent("Server");
        s.setHost("xxx.dnslog.cn");
        DesktopProbeShellGenerateResult result = service.generate(s);

        assertTrue(result.getProbeShellResult().getShellSize() > 0);
        DnsLogConfig config = (DnsLogConfig) result.getProbeShellResult().getProbeContentConfig();
        assertEquals("xxx.dnslog.cn", config.getHost());
    }

    @Test
    void generatesSleepProbe() {
        ProbeShellFormState s = baseState();
        s.setProbeMethod("Sleep");
        s.setProbeContent("Server");
        s.setSleepServer("Tomcat");
        s.setSeconds("3");
        DesktopProbeShellGenerateResult result = service.generate(s);

        assertTrue(result.getProbeShellResult().getShellSize() > 0);
        SleepConfig config = (SleepConfig) result.getProbeShellResult().getProbeContentConfig();
        assertEquals(1, config.getEffectiveSleepRules().size());
        assertEquals("Tomcat", config.getEffectiveSleepRules().get(0).getServer());
        assertEquals(3, config.getEffectiveSleepRules().get(0).getSleepSeconds());
    }

    @Test
    void generatesSleepProbeWithMultipleOrderedRules() {
        ProbeShellFormState s = baseState();
        s.setProbeMethod("Sleep");
        s.setProbeContent("Server");
        s.setSleepRules(java.util.Arrays.asList(
                new SleepRuleFormState("Tomcat", "5"),
                new SleepRuleFormState("Jetty", "10"),
                new SleepRuleFormState("BES", "15"),
                new SleepRuleFormState("TongWeb", "20")));

        DesktopProbeShellGenerateResult result = service.generate(s);

        SleepConfig config = (SleepConfig) result.getProbeShellResult().getProbeContentConfig();
        assertEquals(4, config.getEffectiveSleepRules().size());
        assertEquals("Tomcat", config.getEffectiveSleepRules().get(0).getServer());
        assertEquals(5, config.getEffectiveSleepRules().get(0).getSleepSeconds());
        assertEquals("TongWeb", config.getEffectiveSleepRules().get(3).getServer());
        assertEquals(20, config.getEffectiveSleepRules().get(3).getSleepSeconds());
    }

    @Test
    void explicitShellClassNameIsKept() {
        ProbeShellFormState s = baseState();
        s.setShellClassName("com.example.MyProbe");
        DesktopProbeShellGenerateResult result = service.generate(s);
        assertEquals("com.example.MyProbe", result.getProbeShellResult().getShellClassName());
    }

    @Test
    void lambdaSuffixAppendsToClassName() {
        ProbeShellFormState s = baseState();
        s.setShellClassName("com.example.MyProbe");
        s.setLambdaSuffix(true);
        DesktopProbeShellGenerateResult result = service.generate(s);
        assertTrue(result.getProbeShellResult().getShellClassName().startsWith("com.example.MyProbe"));
        assertTrue(result.getProbeShellResult().getShellClassName().length() > "com.example.MyProbe".length());
    }

    @Test
    void springGzipJdk17PackerForcesExpressionPackageForProbe() {
        ProbeShellFormState s = baseState();
        s.setPackingMethod(Packers.SpELSpringGzipJDK17);
        s.setShellClassName("com.example.MyProbe");
        DesktopProbeShellGenerateResult result = service.generate(s);

        assertTrue(PackerSupport.isSpringExpressionClassName(result.getProbeShellResult().getShellClassName()),
                result.getProbeShellResult().getShellClassName());
        assertFalse(result.getPackResult().isEmpty());
    }

    @Test
    void unknownPackerNameThrows() {
        ProbeShellFormState s = baseState();
        s.setPackingMethod("NoSuchPacker");
        try {
            service.generate(s);
            fail("should throw for unknown packer");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("NoSuchPacker"));
        }
    }

    @Test
    void enabledProbeExtensionModifiesGeneratedShell() {
        ProbeShellResultExtensionRegistry registry = ProbeShellResultExtensionRegistry.getInstance();
        registry.reset();
        try {
            registry.register(new ProbeFieldExtension());
            ProbeShellFormState s = baseState();
            s.setBytecodeExtension("gui-probe-field", true);

            DesktopProbeShellGenerateResult result = service.generate(s);
            ProbeShellResult probeResult = result.getProbeShellResult();

            assertTrue(new String(probeResult.getShellBytes(), StandardCharsets.ISO_8859_1)
                    .contains("guiProbeMarker"));
            assertEquals(probeResult.getShellBytes().length, probeResult.getShellSize());
            assertEquals(Base64.getEncoder().encodeToString(probeResult.getShellBytes()),
                    probeResult.getShellBytesBase64Str());
        } finally {
            registry.reset();
        }
    }

    @ProbeShellResultExtensionMeta(id = "gui-probe-field", order = 10)
    static class ProbeFieldExtension implements ProbeShellResultExtension {
        @Override
        public void modify(ProbeShellResult result) {
            ClassReader reader = new ClassReader(result.getShellBytes());
            ClassWriter writer = new ClassWriter(0);
            reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                @Override
                public void visitEnd() {
                    visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                            "guiProbeMarker", "Ljava/lang/String;", null, "gui").visitEnd();
                    super.visitEnd();
                }
            }, 0);
            result.setShellBytes(writer.toByteArray());
        }
    }
}
