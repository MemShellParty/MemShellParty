package com.reajason.javaweb.desktop.memshell.controller;

import com.reajason.javaweb.desktop.memshell.model.ProbeShellFormState;
import com.reajason.javaweb.desktop.memshell.model.SleepRuleFormState;
import com.reajason.javaweb.desktop.memshell.service.ConfigCatalogService;
import com.reajason.javaweb.desktop.memshell.validation.ProbeShellValidator;
import com.reajason.javaweb.packer.PackerCategory;
import com.reajason.javaweb.probe.ProbeShellResult;
import com.reajason.javaweb.probe.ProbeShellResultExtensionRegistry;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtension;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtensionMeta;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProbeShellFormControllerTest {

    private ProbeShellFormController newController() {
        return new ProbeShellFormController(new ConfigCatalogService(), new ProbeShellValidator());
    }

    @Test
    void initialDefaultsAreReconciled() {
        ProbeShellFormController c = newController();
        ProbeShellFormState s = c.getState();
        assertEquals("ResponseBody", s.getProbeMethod());
        assertEquals("Command", s.getProbeContent());
        assertFalse(s.getPackingMethod().isEmpty());
        assertTrue(c.getProbeContents().contains(s.getProbeContent()));
        assertTrue(c.validate().isValid());
    }

    @Test
    void methodChangeResetsContentToFirstAllowed() {
        ProbeShellFormController c = newController();
        c.setProbeMethod("DNSLog");
        assertEquals("JDK", c.getState().getProbeContent());
        c.setProbeMethod("Sleep");
        assertEquals("Server", c.getState().getProbeContent());
    }

    @Test
    void methodChangeResetsSleepDefaults() {
        ProbeShellFormController c = newController();
        c.setProbeMethod("Sleep");
        c.setSleepServer("Jetty");
        c.setSeconds("30");
        c.setProbeMethod("ResponseBody");
        assertEquals("Tomcat", c.getState().getSleepServer());
        assertEquals("5", c.getState().getSeconds());
    }

    @Test
    void dnsLogRequiresHost() {
        ProbeShellFormController c = newController();
        c.setProbeMethod("DNSLog");
        c.setHost("");
        ProbeShellValidator.Result invalid = c.validate();
        assertFalse(invalid.isValid());
        assertNotNull(invalid.getFieldErrors().get("host"));

        c.setHost("xxx.dnslog.cn");
        assertTrue(c.validate().isValid());
    }

    @Test
    void sleepSecondsMustBePositiveInteger() {
        ProbeShellFormController c = newController();
        c.setProbeMethod("Sleep");

        c.setSeconds("0");
        assertFalse(c.validate().isValid());
        c.setSeconds("abc");
        assertFalse(c.validate().isValid());
        c.setSeconds("3");
        assertTrue(c.validate().isValid());
    }

    @Test
    void multipleSleepRulesValidateAndCopyIndependently() {
        ProbeShellFormController c = newController();
        c.setProbeMethod("Sleep");
        c.addSleepRule();
        c.updateSleepRuleServer(1, "Jetty");
        c.updateSleepRuleSeconds(1, "10");

        assertEquals(2, c.getState().getSleepRules().size());
        assertTrue(c.validate().isValid());

        ProbeShellFormState snapshot = c.getState().copy();
        c.updateSleepRuleSeconds(1, "20");
        assertEquals("10", snapshot.getSleepRules().get(1).getSeconds());

        c.updateSleepRuleServer(1, "Tomcat");
        assertTrue(c.validate().getFieldErrors().containsKey("sleepRules[1].server"));
        c.updateSleepRuleServer(1, "Jetty");
        c.updateSleepRuleSeconds(1, "abc");
        assertTrue(c.validate().getFieldErrors().containsKey("sleepRules[1].seconds"));

        c.setSleepRules(java.util.Collections.emptyList());
        assertTrue(c.validate().getFieldErrors().containsKey("sleepRules"));
    }

    @Test
    void packersExcludeAgentJarAndXxl() {
        ProbeShellFormController c = newController();
        List<PackerCategory> packers = c.getFilteredPackers();
        assertFalse(packers.isEmpty());
        for (PackerCategory category : packers) {
            String name = category.getName();
            String lower = name.toLowerCase(Locale.ROOT);
            assertFalse(name.startsWith("Agent"), name);
            assertFalse(lower.startsWith("xxl"), name);
            assertFalse(lower.endsWith("jar"), name);
        }
        // 探测马目录无状态过滤，选择恒有效
        assertNotNull(c.findCategoryOf(c.getState().getPackingMethod()));
    }

    @Test
    void responseServersComeFromGenerator() {
        ProbeShellFormController c = newController();
        List<String> servers = c.getResponseServers();
        assertFalse(servers.isEmpty());
        assertTrue(servers.contains("Tomcat"));
    }

    @Test
    void responseHeaderMethodSharesContentAndRequiresValidHeaderName() {
        ProbeShellFormController c = newController();
        c.setProbeMethod("ResponseHeader");
        assertTrue(c.getProbeContents().contains("Command"));

        c.setRespHeaderName("X-Bad Header");
        assertFalse(c.validate().isValid());
        assertNotNull(c.validate().getFieldErrors().get("respHeaderName"));

        c.setRespHeaderName("X-Result");
        assertTrue(c.validate().isValid());
    }

    @Test
    void jdkChangeAutoEnablesBypass() {
        ProbeShellFormController c = newController();
        c.setTargetJdkVersion("61");
        assertTrue(c.getState().isByPassJavaModule());
        c.setTargetJdkVersion("50");
        assertFalse(c.getState().isByPassJavaModule());
    }

    @Test
    void snapshotCopyIsIndependent() {
        ProbeShellFormController c = newController();
        ProbeShellFormState snapshot = c.getState().copy();
        c.setHost("changed.dnslog.cn");
        assertFalse(snapshot.getHost().equals(c.getState().getHost()));
    }

    @Test
    void probeResultExtensionsDefaultFromCatalogAndSurviveSnapshotCopy() {
        ProbeShellResultExtensionRegistry registry = ProbeShellResultExtensionRegistry.getInstance();
        registry.reset();
        try {
            registry.register(new ProbeDefaultEnabledExtension());
            ProbeShellFormController c = newController();

            assertEquals(1, c.getResultExtensions().size());
            assertEquals("gui-probe-extension", c.getResultExtensions().get(0).getId());
            assertTrue(c.isBytecodeExtensionEnabled("gui-probe-extension"));
            c.setBytecodeExtension("gui-probe-extension", false);
            assertFalse(c.getState().isBytecodeExtensionEnabled("gui-probe-extension"));
            ProbeShellFormState snapshot = c.getState().copy();
            assertFalse(snapshot.isBytecodeExtensionEnabled("gui-probe-extension"));
        } finally {
            registry.reset();
        }
    }

    @ProbeShellResultExtensionMeta(id = "gui-probe-extension", label = "GUI Probe Test", defaultEnabled = true)
    static class ProbeDefaultEnabledExtension implements ProbeShellResultExtension {
        @Override
        public void modify(ProbeShellResult result) {
        }
    }
}
