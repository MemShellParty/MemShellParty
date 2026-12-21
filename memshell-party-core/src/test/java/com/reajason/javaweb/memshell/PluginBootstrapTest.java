package com.reajason.javaweb.memshell;

import com.reajason.javaweb.memshell.spi.MemShellResultExtension;
import com.reajason.javaweb.memshell.spi.ServerProvider;
import com.reajason.javaweb.packer.ClassPackerConfig;
import com.reajason.javaweb.probe.ProbeShellResultExtensionRegistry;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtension;
import net.bytebuddy.description.type.TypeDescription;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginBootstrapTest {
    @TempDir
    Path tempDir;

    @BeforeEach
    @AfterEach
    void resetRegistries() {
        MemShellRegistry.getInstance().reset();
        PackerRegistry.getInstance().reset();
        MemShellResultExtensionRegistry.getInstance().reset();
        ProbeShellResultExtensionRegistry.getInstance().reset();
    }

    @Test
    void resolvesJarSiblingDirectoryAndRelativeOverride() throws Exception {
        Path launchJar = Files.createFile(tempDir.resolve("party.jar"));
        Path base = PluginBootstrap.launchBaseDirectory(
                launchJar.toString(), launchJar + " --server.port=0", tempDir.resolve("cwd").toString());
        assertEquals(tempDir, base);
        assertEquals(tempDir.resolve("plugins"), PluginBootstrap.resolvePluginDirectory(null, base));
        assertEquals(tempDir.resolve("extensions"),
                PluginBootstrap.resolvePluginDirectory("extensions", base));

        Path fallback = tempDir.resolve("cwd");
        assertEquals(fallback, PluginBootstrap.launchBaseDirectory(
                launchJar + File.pathSeparator + tempDir.resolve("other.jar"), launchJar.toString(), fallback.toString()));
        assertEquals(fallback, PluginBootstrap.launchBaseDirectory(
                launchJar.toString(), "org.example.Main", fallback.toString()));
    }

    @Test
    void scansOnlyTopLevelJarsInFileNameOrder() throws Exception {
        Files.createDirectories(tempDir.resolve("nested"));
        Files.write(tempDir.resolve("b.jar"), new byte[0]);
        Files.write(tempDir.resolve("a.JAR"), new byte[0]);
        Files.write(tempDir.resolve("ignored.txt"), new byte[0]);
        Files.write(tempDir.resolve("nested/c.jar"), new byte[0]);
        List<String> warnings = new ArrayList<>();

        List<Path> jars = PluginBootstrap.scanPluginJars(tempDir, warnings);

        assertEquals(Arrays.asList(tempDir.resolve("a.JAR"), tempDir.resolve("b.jar")), jars);
        assertTrue(warnings.isEmpty());
    }

    @Test
    void discoversThreeSpiTypesAndIsolatesDuplicatesAndBrokenProvider() throws Exception {
        createMalformedPluginJar();
        createPluginJar("a.jar", "fixture.a", "First", true);
        createPluginJar("b.jar", "fixture.b", "Second", false);
        ClassLoader original = Thread.currentThread().getContextClassLoader();

        PluginLoadResult result = PluginBootstrap.load(tempDir, getClass().getClassLoader());

        assertSame(original, Thread.currentThread().getContextClassLoader());
        assertEquals(2, result.getPluginJars().size());
        assertTrue(MemShellRegistry.getInstance().getSupportedServers().contains("SharedServer"));
        assertTrue(MemShellRegistry.getInstance().getSupportedTools().contains("SharedTool"));
        assertTrue(MemShellRegistry.getInstance().getServer("SharedServer").getClass().getName()
                .startsWith("fixture.a.FirstServerProvider"));
        assertEquals("fixture.a.FirstToolProvider",
                MemShellRegistry.getInstance().getToolProvider("SharedTool").getClass().getName());
        assertEquals("first", PackerRegistry.getInstance().get("SharedPacker")
                .pack(ClassPackerConfig.of("example.Payload", new byte[]{1}, "AQ==", false)));
        assertTrue(result.getWarnings().stream().anyMatch(message -> message.contains("0-bad.jar")),
                "坏 jar 应被隔离: " + result.getWarnings());
        assertTrue(result.getWarnings().stream().anyMatch(message -> message.contains("broken-fixture")),
                "坏 provider 应产生诊断: " + result.getWarnings());
        assertTrue(result.getWarnings().stream().anyMatch(message -> message.contains("broken-server-fixture")));
        assertTrue(result.getWarnings().stream().anyMatch(message -> message.contains("broken-tool-fixture")));
        assertFalse(MemShellRegistry.getInstance().getSupportedServers().contains("BrokenServer"));
        assertFalse(MemShellRegistry.getInstance().getSupportedTools().contains("BrokenTool"));
        assertTrue(result.getWarnings().stream().anyMatch(message -> message.contains("Server 重名: SharedServer")));
        assertTrue(result.getWarnings().stream().anyMatch(message -> message.contains("ShellTool 重名: SharedTool")));
        assertTrue(result.getWarnings().stream().anyMatch(message -> message.contains("Packer 重名: SharedPacker")));

        List<MemShellResultExtensionRegistry.Descriptor> memShellExtensions =
                MemShellResultExtensionRegistry.getInstance().listDescriptors();
        assertEquals(1, memShellExtensions.size());
        assertEquals("SharedExtension", memShellExtensions.get(0).getId());
        assertEquals("Extension-First", memShellExtensions.get(0).getLabel());
        assertTrue(result.getWarnings().stream()
                .anyMatch(message -> message.contains("MemShellResultExtension 重名: SharedExtension")));
        assertTrue(result.getWarnings().stream()
                .anyMatch(message -> message.contains("broken-memshell-extension-fixture")));

        List<ProbeShellResultExtensionRegistry.Descriptor> probeExtensions =
                ProbeShellResultExtensionRegistry.getInstance().listDescriptors();
        assertEquals(1, probeExtensions.size());
        assertEquals("SharedProbeExtension", probeExtensions.get(0).getId());
        assertEquals("Probe-First", probeExtensions.get(0).getLabel());
        assertTrue(result.getWarnings().stream()
                .anyMatch(message -> message.contains("ProbeShellResultExtension 重名: SharedProbeExtension")));
        assertTrue(result.getWarnings().stream()
                .anyMatch(message -> message.contains("broken-probe-extension-fixture")));
    }

    @Test
    void readsPluginDescriptorIncludingUtf8() throws Exception {
        Path jar = tempDir.resolve("描述插件.jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry("META-INF/memshell-party-plugin.properties"));
            output.write(("name=示例插件\n"
                    + "version=1.2.3\n"
                    + "author=作者\n"
                    + "description=中文描述\n"
                    + "homepage=https://example.com/plugin\n"
                    + "license=MIT\n"
                    + "source=https://example.com/src\n").getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }

        PluginLoadResult result = PluginBootstrap.load(tempDir, getClass().getClassLoader());

        assertEquals(1, result.getPlugins().size());
        PluginDescriptor descriptor = result.getPlugins().get(0);
        assertEquals("描述插件.jar", descriptor.getJarFileName());
        assertEquals("示例插件", descriptor.getName());
        assertEquals("1.2.3", descriptor.getVersion());
        assertEquals("作者", descriptor.getAuthor());
        assertEquals("中文描述", descriptor.getDescription());
        assertEquals("https://example.com/plugin", descriptor.getHomepage());
        assertEquals("MIT", descriptor.getLicense());
        assertEquals("https://example.com/src", descriptor.getSource());
        assertTrue(descriptor.getSpiServices().isEmpty());
        assertTrue(descriptor.isLoaded());
        assertNull(descriptor.getLoadError());
    }

    @Test
    void fallsBackToManifestAndListsBrokenJar() throws Exception {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("Implementation-Title", "Manifest Plugin");
        manifest.getMainAttributes().putValue("Implementation-Version", "2.0.0");
        manifest.getMainAttributes().putValue("Implementation-Vendor", "Vendor");
        manifest.getMainAttributes().putValue("Implementation-URL", "https://example.com/manifest");
        Path manifestJar = tempDir.resolve("manifest-plugin.jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(manifestJar), manifest)) {
            addService(output, "com.reajason.javaweb.memshell.spi.ServerProvider",
                    "fixture.MissingProvider");
        }
        createMalformedPluginJar();

        PluginLoadResult result = PluginBootstrap.load(tempDir, getClass().getClassLoader());

        PluginDescriptor manifestPlugin = result.getPlugins().stream()
                .filter(plugin -> "manifest-plugin.jar".equals(plugin.getJarFileName()))
                .findFirst().orElseThrow(() -> new AssertionError("plugin descriptor not found"));
        assertEquals("Manifest Plugin", manifestPlugin.getName());
        assertEquals("2.0.0", manifestPlugin.getVersion());
        assertEquals("Vendor", manifestPlugin.getAuthor());
        assertEquals("https://example.com/manifest", manifestPlugin.getHomepage());
        assertTrue(manifestPlugin.isLoaded());

        PluginDescriptor broken = result.getPlugins().stream()
                .filter(plugin -> "0-bad.jar".equals(plugin.getJarFileName()))
                .findFirst().orElseThrow(() -> new AssertionError("plugin descriptor not found"));
        assertEquals("0-bad", broken.getName());
        assertFalse(broken.isLoaded());
        assertNotNull(broken.getLoadError());
        assertTrue(broken.getSpiServices().contains("Packer"));
    }

    @Test
    void brokenDescriptorDoesNotPreventPluginLoad() throws Exception {
        Path jar = tempDir.resolve("broken-descriptor.jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry("META-INF/memshell-party-plugin.properties"));
            output.write("name=\\uZZZZ\n".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
            addService(output, "com.reajason.javaweb.memshell.spi.ServerProvider",
                    "fixture.MissingProvider");
        }

        PluginLoadResult result = PluginBootstrap.load(tempDir, getClass().getClassLoader());

        PluginDescriptor descriptor = result.getPlugins().stream()
                .filter(plugin -> "broken-descriptor.jar".equals(plugin.getJarFileName()))
                .findFirst().orElseThrow(() -> new AssertionError("plugin descriptor not found"));
        assertTrue(descriptor.isLoaded());
        assertEquals("broken-descriptor", descriptor.getName());
        assertTrue(result.getWarnings().stream().anyMatch(message -> message.contains("读取插件描述失败")));
    }

    @Test
    void validationAcceptsCompletePlugin() throws Exception {
        createValidationJar("valid.jar", "fixture.v.FixtureInjector", validInjectorSource(),
                "fixture.v.FixtureShell");

        PluginValidationReport report = PluginBootstrap.validate(tempDir, getClass().getClassLoader());

        assertTrue(report.isValid(), report.getErrors().toString());
        assertFalse(report.hasWarnings(), report.getWarnings().toString());
        assertEquals(1, report.getPluginJars().size());
        // 校验只读：不能把 provider 注册进进程内注册表
        assertFalse(MemShellRegistry.getInstance().getSupportedServers().contains("ValidationServer"));
        assertTrue(MemShellResultExtensionRegistry.getInstance().listDescriptors().isEmpty());
        assertTrue(ProbeShellResultExtensionRegistry.getInstance().listDescriptors().isEmpty());
    }

    @Test
    void validationReportsInvalidResultExtensionMeta() throws Exception {
        Path sourceRoot = tempDir.resolve("ext-src");
        Path classes = tempDir.resolve("ext-classes");
        Files.createDirectories(sourceRoot);
        Files.createDirectories(classes);
        List<File> sources = new ArrayList<File>();
        sources.add(writeSource(sourceRoot, "fixture/e", "NoMetaMemShellExtension",
                "package fixture.e;\n"
                        + "import com.reajason.javaweb.memshell.*;\n"
                        + "import com.reajason.javaweb.memshell.spi.*;\n"
                        + "public class NoMetaMemShellExtension implements MemShellResultExtension {\n"
                        + "  public void modify(MemShellResult result) { }\n"
                        + "}\n"));
        sources.add(writeSource(sourceRoot, "fixture/e", "DupOneExtension",
                "package fixture.e;\n"
                        + "import com.reajason.javaweb.memshell.*;\n"
                        + "import com.reajason.javaweb.memshell.spi.*;\n"
                        + "@MemShellResultExtensionMeta(id=\"dup\")\n"
                        + "public class DupOneExtension implements MemShellResultExtension {\n"
                        + "  public void modify(MemShellResult result) { }\n"
                        + "}\n"));
        sources.add(writeSource(sourceRoot, "fixture/e", "DupTwoExtension",
                "package fixture.e;\n"
                        + "import com.reajason.javaweb.memshell.*;\n"
                        + "import com.reajason.javaweb.memshell.spi.*;\n"
                        + "@MemShellResultExtensionMeta(id=\"dup\")\n"
                        + "public class DupTwoExtension implements MemShellResultExtension {\n"
                        + "  public void modify(MemShellResult result) { }\n"
                        + "}\n"));
        sources.add(writeSource(sourceRoot, "fixture/e", "BadProbeExtension",
                "package fixture.e;\n"
                        + "import com.reajason.javaweb.probe.*;\n"
                        + "import com.reajason.javaweb.probe.spi.*;\n"
                        + "public class BadProbeExtension implements ProbeShellResultExtension {\n"
                        + "  public void modify(ProbeShellResult result) { }\n"
                        + "}\n"));
        compile(sources, classes);

        Path jar = tempDir.resolve("bad-extensions.jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            try (Stream<Path> paths = Files.walk(classes)) {
                for (Path classFile : (Iterable<Path>) paths.filter(Files::isRegularFile)::iterator) {
                    String entryName = classes.relativize(classFile).toString().replace(File.separatorChar, '/');
                    output.putNextEntry(new JarEntry(entryName));
                    output.write(Files.readAllBytes(classFile));
                    output.closeEntry();
                }
            }
            addService(output, "com.reajason.javaweb.memshell.spi.MemShellResultExtension",
                    "fixture.e.NoMetaMemShellExtension\nfixture.e.DupOneExtension\nfixture.e.DupTwoExtension");
            addService(output, "com.reajason.javaweb.probe.spi.ProbeShellResultExtension",
                    "fixture.e.BadProbeExtension");
        }

        PluginValidationReport report = PluginBootstrap.validate(tempDir, getClass().getClassLoader());

        assertFalse(report.isValid());
        assertTrue(report.getErrors().stream()
                .anyMatch(message -> message.contains("缺少 @MemShellResultExtensionMeta")), report.getErrors().toString());
        assertTrue(report.getErrors().stream()
                .anyMatch(message -> message.contains("MemShellResultExtension id 重复: dup")), report.getErrors().toString());
        assertTrue(report.getErrors().stream()
                .anyMatch(message -> message.contains("缺少 @ProbeShellResultExtensionMeta")), report.getErrors().toString());
    }

    @Test
    void validationReportsMissingInjectorTemplate() throws Exception {
        createValidationJar("missing-injector.jar", "fixture.v.MissingInjector", validInjectorSource(),
                "fixture.v.FixtureShell");

        PluginValidationReport report = PluginBootstrap.validate(tempDir, getClass().getClassLoader());

        assertFalse(report.isValid());
        assertTrue(report.getErrors().stream().anyMatch(message -> message.contains("注入器模板不存在")),
                report.getErrors().toString());
    }

    @Test
    void validationReportsMissingShellTemplate() throws Exception {
        createValidationJar("missing-shell.jar", "fixture.v.FixtureInjector", validInjectorSource(),
                "fixture.v.MissingShell");

        PluginValidationReport report = PluginBootstrap.validate(tempDir, getClass().getClassLoader());

        assertFalse(report.isValid());
        assertTrue(report.getErrors().stream().anyMatch(message -> message.contains("shell 模板不存在")),
                report.getErrors().toString());
    }

    @Test
    void validationReportsInjectorContractViolation() throws Exception {
        String incompleteInjector = "package fixture.v;\n"
                + "public class FixtureInjector {\n"
                + "  public String getClassName() { return \"x\"; }\n"
                + "}\n";
        createValidationJar("contract.jar", "fixture.v.FixtureInjector", incompleteInjector,
                "fixture.v.FixtureShell");

        PluginValidationReport report = PluginBootstrap.validate(tempDir, getClass().getClassLoader());

        assertFalse(report.isValid());
        assertTrue(report.getErrors().stream().anyMatch(message -> message.contains("getBase64String")),
                report.getErrors().toString());
    }

    @Test
    void validationAcceptsServerToolMappingOverride() throws Exception {
        createValidationJar("override.jar", "fixture.v.FixtureInjector", validInjectorSource(),
                "fixture.v.FixtureShell", "fixture.v.FixtureShell", true);

        PluginValidationReport report = PluginBootstrap.validate(tempDir, getClass().getClassLoader());

        assertTrue(report.isValid(), report.getErrors().toString());
    }

    @Test
    void validationReportsMissingOverrideShellTemplate() throws Exception {
        createValidationJar("override-missing-shell.jar", "fixture.v.FixtureInjector", validInjectorSource(),
                "fixture.v.FixtureShell", "fixture.v.MissingShell", true);

        PluginValidationReport report = PluginBootstrap.validate(tempDir, getClass().getClassLoader());

        assertFalse(report.isValid());
        assertTrue(report.getErrors().stream().anyMatch(message -> message.contains("覆盖的 shell 模板不存在")),
                report.getErrors().toString());
    }

    @Test
    void validationReportsOverrideWithoutInjector() throws Exception {
        createValidationJar("override-no-injector.jar", "fixture.v.FixtureInjector", validInjectorSource(),
                "fixture.v.FixtureShell", "fixture.v.FixtureShell", false);

        PluginValidationReport report = PluginBootstrap.validate(tempDir, getClass().getClassLoader());

        assertFalse(report.isValid());
        assertTrue(report.getErrors().stream().anyMatch(message -> message.contains("覆盖的 shellType 没有注入器")),
                report.getErrors().toString());
    }

    @Test
    void validationReportsMalformedServiceEntry() throws Exception {
        Path jar = tempDir.resolve("bad-entry.jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            addService(output, "com.reajason.javaweb.memshell.spi.ServerProvider", "not a class name");
        }

        PluginValidationReport report = PluginBootstrap.validate(tempDir, getClass().getClassLoader());

        assertFalse(report.isValid());
        assertTrue(report.getErrors().stream().anyMatch(message -> message.contains("无效 SPI 实现类名")),
                report.getErrors().toString());
    }

    @Test
    void validationOfMissingDirectoryIsValid() {
        PluginValidationReport report = PluginBootstrap.validate(
                tempDir.resolve("absent"), getClass().getClassLoader());

        assertTrue(report.isValid(), report.getErrors().toString());
        assertTrue(report.getPluginJars().isEmpty());
    }

    private void createValidationJar(String jarName, String injectorClassName, String injectorSource,
                                     String shellClassName) throws Exception {
        createValidationJar(jarName, injectorClassName, injectorSource, shellClassName, null, false);
    }

    private void createValidationJar(String jarName, String injectorClassName, String injectorSource,
                                     String shellClassName, String overrideShellClassName,
                                     boolean declareOverrideInjector) throws Exception {
        Path sourceRoot = tempDir.resolve(jarName + "-src");
        Path classes = tempDir.resolve(jarName + "-classes");
        Files.createDirectories(sourceRoot);
        Files.createDirectories(classes);
        List<File> sources = new ArrayList<>();
        sources.add(writeSource(sourceRoot, "fixture/v", "ValidationServerProvider",
                validationServerSource(injectorClassName, overrideShellClassName, declareOverrideInjector)));
        sources.add(writeSource(sourceRoot, "fixture/v", "ValidationToolProvider",
                validationToolSource(shellClassName)));
        sources.add(writeSource(sourceRoot, "fixture/v", "ValidationConfig",
                "package fixture.v;\n"
                        + "import com.reajason.javaweb.memshell.config.ShellToolConfig;\n"
                        + "public class ValidationConfig extends ShellToolConfig { }\n"));
        sources.add(writeSource(sourceRoot, "fixture/v", "ValidationGenerator",
                "package fixture.v;\n"
                        + "import com.reajason.javaweb.ShellGenerator;\n"
                        + "import com.reajason.javaweb.memshell.config.ShellConfig;\n"
                        + "public class ValidationGenerator implements ShellGenerator {\n"
                        + "  public ValidationGenerator(ShellConfig shellConfig, ValidationConfig config) { }\n"
                        + "  public byte[] getBytes() { return new byte[0]; }\n"
                        + "}\n"));
        sources.add(writeSource(sourceRoot, "fixture/v", "FixtureShell",
                "package fixture.v;\npublic class FixtureShell { }\n"));
        sources.add(writeSource(sourceRoot, "fixture/v", "FixtureInjector", injectorSource));
        sources.add(writeSource(sourceRoot, "fixture/v", "ValidationMemShellExtension",
                "package fixture.v;\n"
                        + "import com.reajason.javaweb.memshell.*;\n"
                        + "import com.reajason.javaweb.memshell.spi.*;\n"
                        + "@MemShellResultExtensionMeta(id=\"validation-memshell-extension\", label=\"Validation\")\n"
                        + "public class ValidationMemShellExtension implements MemShellResultExtension {\n"
                        + "  public void modify(MemShellResult result) { }\n"
                        + "}\n"));
        sources.add(writeSource(sourceRoot, "fixture/v", "ValidationProbeExtension",
                "package fixture.v;\n"
                        + "import com.reajason.javaweb.probe.*;\n"
                        + "import com.reajason.javaweb.probe.spi.*;\n"
                        + "@ProbeShellResultExtensionMeta(id=\"validation-probe-extension\", label=\"Validation\")\n"
                        + "public class ValidationProbeExtension implements ProbeShellResultExtension {\n"
                        + "  public void modify(ProbeShellResult result) { }\n"
                        + "}\n"));
        compile(sources, classes);

        Path jar = tempDir.resolve(jarName);
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            try (Stream<Path> paths = Files.walk(classes)) {
                for (Path classFile : (Iterable<Path>) paths.filter(Files::isRegularFile)::iterator) {
                    String entryName = classes.relativize(classFile).toString().replace(File.separatorChar, '/');
                    output.putNextEntry(new JarEntry(entryName));
                    output.write(Files.readAllBytes(classFile));
                    output.closeEntry();
                }
            }
            addService(output, "com.reajason.javaweb.memshell.spi.ServerProvider",
                    "fixture.v.ValidationServerProvider");
            addService(output, "com.reajason.javaweb.memshell.spi.ShellToolProvider",
                    "fixture.v.ValidationToolProvider");
            addService(output, "com.reajason.javaweb.memshell.spi.MemShellResultExtension",
                    "fixture.v.ValidationMemShellExtension");
            addService(output, "com.reajason.javaweb.probe.spi.ProbeShellResultExtension",
                    "fixture.v.ValidationProbeExtension");
        }
    }

    private static String validationServerSource(String injectorClassName, String overrideShellClassName,
                                                 boolean declareOverrideInjector) {
        StringBuilder source = new StringBuilder("package fixture.v;\n"
                + "import java.util.*;\n"
                + "import com.reajason.javaweb.memshell.server.*;\n"
                + "import com.reajason.javaweb.memshell.spi.*;\n"
                + "@ServerMeta(name=\"ValidationServer\")\n"
                + "public class ValidationServerProvider implements ServerProvider {\n"
                + "  public AbstractServer createServer() { return new AbstractServer() {\n"
                + "    public InjectorMapping getShellInjectorMapping() {\n"
                + "      return InjectorMapping.builder().addInjector(\"Fixture\", \"" + injectorClassName + "\")"
                + (declareOverrideInjector ? ".addInjector(\"Override\", \"" + injectorClassName + "\")" : "")
                + ".build();\n"
                + "    }\n");
        if (overrideShellClassName != null) {
            source.append("    public Map<String, ToolMapping> getToolMappingOverrides() {\n"
                    + "      return Collections.singletonMap(\"ValidationTool\",\n"
                    + "          ToolMapping.builder().addShellClass(\"Override\", \""
                    + overrideShellClassName + "\").build());\n"
                    + "    }\n");
        }
        source.append("  }; }\n"
                + "}\n");
        return source.toString();
    }

    private static String validationToolSource(String shellClassName) {
        return "package fixture.v;\n"
                + "import com.reajason.javaweb.ShellGenerator;\n"
                + "import com.reajason.javaweb.memshell.config.ShellToolConfig;\n"
                + "import com.reajason.javaweb.memshell.server.ToolMapping;\n"
                + "import com.reajason.javaweb.memshell.spi.*;\n"
                + "@ShellToolMeta(name=\"ValidationTool\")\n"
                + "public class ValidationToolProvider implements ShellToolProvider {\n"
                + "  public ToolMapping getToolMapping() {\n"
                + "    return ToolMapping.builder().addShellClass(\"Fixture\", \""
                + shellClassName + "\").build();\n"
                + "  }\n"
                + "  public Class<? extends ShellToolConfig> getConfigClass() { return ValidationConfig.class; }\n"
                + "  public Class<? extends ShellGenerator> getGeneratorClass() { return ValidationGenerator.class; }\n"
                + "}\n";
    }

    private static String validInjectorSource() {
        return "package fixture.v;\n"
                + "public class FixtureInjector {\n"
                + "  public String getClassName() { return \"x\"; }\n"
                + "  public String getBase64String() { return \"\"; }\n"
                + "}\n";
    }

    private void createMalformedPluginJar() throws IOException {
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(tempDir.resolve("0-bad.jar")))) {
            output.putNextEntry(new JarEntry("META-INF/services/com.reajason.javaweb.packer.Packer"));
            output.write("not a class name\n".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
    }

    private void createPluginJar(String jarName, String packageName, String prefix, boolean broken) throws Exception {
        Path sourceRoot = tempDir.resolve(jarName + "-src");
        Path classes = tempDir.resolve(jarName + "-classes");
        Files.createDirectories(sourceRoot);
        Files.createDirectories(classes);
        List<File> sources = new ArrayList<>();
        String packagePath = packageName.replace('.', '/');
        sources.add(writeSource(sourceRoot, packagePath, prefix + "ServerProvider", serverSource(packageName, prefix)));
        sources.add(writeSource(sourceRoot, packagePath, prefix + "ToolProvider", toolSource(packageName, prefix)));
        sources.add(writeSource(sourceRoot, packagePath, prefix + "Packer", packerSource(packageName, prefix, "first".equalsIgnoreCase(prefix) ? "first" : "second")));
        sources.add(writeSource(sourceRoot, packagePath, prefix + "MemShellExtension",
                memShellExtensionSource(packageName, prefix, "first".equalsIgnoreCase(prefix) ? "First" : "Second")));
        sources.add(writeSource(sourceRoot, packagePath, prefix + "ProbeExtension",
                probeExtensionSource(packageName, prefix, "first".equalsIgnoreCase(prefix) ? "First" : "Second")));
        if (broken) {
            sources.add(writeSource(sourceRoot, packagePath, "BrokenServerProvider", brokenServerSource(packageName)));
            sources.add(writeSource(sourceRoot, packagePath, "BrokenToolProvider", brokenToolSource(packageName)));
            sources.add(writeSource(sourceRoot, packagePath, "BrokenPacker", brokenPackerSource(packageName)));
            sources.add(writeSource(sourceRoot, packagePath, "BrokenMemShellExtension", brokenMemShellExtensionSource(packageName)));
            sources.add(writeSource(sourceRoot, packagePath, "BrokenProbeExtension", brokenProbeExtensionSource(packageName)));
        }
        compile(sources, classes);

        Path jar = tempDir.resolve(jarName);
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            try (Stream<Path> paths = Files.walk(classes)) {
                for (Path classFile : (Iterable<Path>) paths.filter(Files::isRegularFile)::iterator) {
                    String entryName = classes.relativize(classFile).toString().replace(File.separatorChar, '/');
                    output.putNextEntry(new JarEntry(entryName));
                    output.write(Files.readAllBytes(classFile));
                    output.closeEntry();
                }
            }
            String servers = packageName + "." + prefix + "ServerProvider"
                    + (broken ? "\n" + packageName + ".BrokenServerProvider" : "");
            addService(output, "com.reajason.javaweb.memshell.spi.ServerProvider", servers);
            String tools = packageName + "." + prefix + "ToolProvider"
                    + (broken ? "\n" + packageName + ".BrokenToolProvider" : "");
            addService(output, "com.reajason.javaweb.memshell.spi.ShellToolProvider", tools);
            String packers = packageName + "." + prefix + "Packer" + (broken ? "\n" + packageName + ".BrokenPacker" : "");
            addService(output, "com.reajason.javaweb.packer.Packer", packers);
            String memShellExtensions = packageName + "." + prefix + "MemShellExtension"
                    + (broken ? "\n" + packageName + ".BrokenMemShellExtension" : "");
            addService(output, "com.reajason.javaweb.memshell.spi.MemShellResultExtension",
                    memShellExtensions);
            String probeExtensions = packageName + "." + prefix + "ProbeExtension"
                    + (broken ? "\n" + packageName + ".BrokenProbeExtension" : "");
            addService(output, "com.reajason.javaweb.probe.spi.ProbeShellResultExtension",
                    probeExtensions);
        }
    }

    private static File writeSource(Path root, String packagePath, String className, String content) throws IOException {
        Path source = root.resolve(packagePath).resolve(className + ".java");
        Files.createDirectories(source.getParent());
        Files.write(source, content.getBytes(StandardCharsets.UTF_8));
        return source.toFile();
    }

    private static void compile(List<File> sources, Path classes) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("Tests require a JDK");
        }
        try (StandardJavaFileManager files = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            files.setLocation(StandardLocation.CLASS_OUTPUT, Collections.singleton(classes.toFile()));
            String classPath = String.join(File.pathSeparator, Arrays.asList(
                    codeSource(ServerProvider.class), codeSource(MemShellRegistry.class),
                    codeSource(com.reajason.javaweb.utils.NameSampler.class), codeSource(TypeDescription.class)));
            List<String> options = Arrays.asList("-classpath", classPath, "-source", "8", "-target", "8");
            boolean success = compiler.getTask(null, files, null, options, null,
                    files.getJavaFileObjectsFromFiles(sources)).call();
            assertTrue(success, "fixture compilation failed");
        }
    }

    private static String codeSource(Class<?> type) throws URISyntaxException {
        return Paths.get(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
    }

    private static void addService(JarOutputStream output, String service, String implementation) throws IOException {
        output.putNextEntry(new JarEntry("META-INF/services/" + service));
        output.write((implementation + "\n").getBytes(StandardCharsets.UTF_8));
        output.closeEntry();
    }

    private static String serverSource(String packageName, String prefix) {
        return "package " + packageName + ";\n"
                + "import com.reajason.javaweb.memshell.server.*;\n"
                + "import com.reajason.javaweb.memshell.spi.*;\n"
                + "@ServerMeta(name=\"SharedServer\")\n"
                + "public class " + prefix + "ServerProvider implements ServerProvider {\n"
                + "  public AbstractServer createServer() { return new AbstractServer() {\n"
                + "    public InjectorMapping getShellInjectorMapping() { return InjectorMapping.builder().build(); }\n"
                + "  }; }\n"
                + "}\n";
    }

    private static String toolSource(String packageName, String prefix) {
        return "package " + packageName + ";\n"
                + "import com.reajason.javaweb.ShellGenerator;\n"
                + "import com.reajason.javaweb.memshell.config.ShellToolConfig;\n"
                + "import com.reajason.javaweb.memshell.server.ToolMapping;\n"
                + "import com.reajason.javaweb.memshell.spi.*;\n"
                + "@ShellToolMeta(name=\"SharedTool\")\n"
                + "public class " + prefix + "ToolProvider implements ShellToolProvider {\n"
                + "  public ToolMapping getToolMapping() { return ToolMapping.builder().build(); }\n"
                + "  public Class<? extends ShellToolConfig> getConfigClass() { return null; }\n"
                + "  public Class<? extends ShellGenerator> getGeneratorClass() { return null; }\n"
                + "}\n";
    }

    private static String packerSource(String packageName, String prefix, String value) {
        return "package " + packageName + ";\n"
                + "import com.reajason.javaweb.packer.*;\n"
                + "@PackerMeta(name=\"SharedPacker\")\n"
                + "public class " + prefix + "Packer implements Packer {\n"
                + "  public String pack(ClassPackerConfig config) { return \"" + value + "\"; }\n"
                + "}\n";
    }

    private static String brokenServerSource(String packageName) {
        return "package " + packageName + ";\n"
                + "import com.reajason.javaweb.memshell.server.AbstractServer;\n"
                + "import com.reajason.javaweb.memshell.spi.*;\n"
                + "@ServerMeta(name=\"BrokenServer\")\n"
                + "public class BrokenServerProvider implements ServerProvider {\n"
                + "  public AbstractServer createServer() { throw new IllegalStateException(\"broken-server-fixture\"); }\n"
                + "}\n";
    }

    private static String brokenToolSource(String packageName) {
        return "package " + packageName + ";\n"
                + "import com.reajason.javaweb.ShellGenerator;\n"
                + "import com.reajason.javaweb.memshell.config.ShellToolConfig;\n"
                + "import com.reajason.javaweb.memshell.server.ToolMapping;\n"
                + "import com.reajason.javaweb.memshell.spi.*;\n"
                + "@ShellToolMeta(name=\"BrokenTool\")\n"
                + "public class BrokenToolProvider implements ShellToolProvider {\n"
                + "  public ToolMapping getToolMapping() { throw new IllegalStateException(\"broken-tool-fixture\"); }\n"
                + "  public Class<? extends ShellToolConfig> getConfigClass() { return null; }\n"
                + "  public Class<? extends ShellGenerator> getGeneratorClass() { return null; }\n"
                + "}\n";
    }

    private static String brokenPackerSource(String packageName) {
        return "package " + packageName + ";\n"
                + "import com.reajason.javaweb.packer.*;\n"
                + "@PackerMeta(name=\"BrokenPacker\")\n"
                + "public class BrokenPacker implements Packer {\n"
                + "  public BrokenPacker() { throw new IllegalStateException(\"broken-fixture\"); }\n"
                + "  public String pack(ClassPackerConfig config) { return \"broken\"; }\n"
                + "}\n";
    }

    private static String memShellExtensionSource(String packageName, String prefix, String label) {
        return "package " + packageName + ";\n"
                + "import com.reajason.javaweb.memshell.*;\n"
                + "import com.reajason.javaweb.memshell.spi.*;\n"
                + "@MemShellResultExtensionMeta(id=\"SharedExtension\", label=\"Extension-" + label + "\", order=10)\n"
                + "public class " + prefix + "MemShellExtension implements MemShellResultExtension {\n"
                + "  public void modify(MemShellResult result) { }\n"
                + "}\n";
    }

    private static String probeExtensionSource(String packageName, String prefix, String label) {
        return "package " + packageName + ";\n"
                + "import com.reajason.javaweb.probe.*;\n"
                + "import com.reajason.javaweb.probe.spi.*;\n"
                + "@ProbeShellResultExtensionMeta(id=\"SharedProbeExtension\", label=\"Probe-" + label + "\", order=10)\n"
                + "public class " + prefix + "ProbeExtension implements ProbeShellResultExtension {\n"
                + "  public void modify(ProbeShellResult result) { }\n"
                + "}\n";
    }

    private static String brokenMemShellExtensionSource(String packageName) {
        return "package " + packageName + ";\n"
                + "import com.reajason.javaweb.memshell.*;\n"
                + "import com.reajason.javaweb.memshell.spi.*;\n"
                + "@MemShellResultExtensionMeta(id=\"BrokenMemShellExtension\")\n"
                + "public class BrokenMemShellExtension implements MemShellResultExtension {\n"
                + "  public BrokenMemShellExtension() { throw new IllegalStateException(\"broken-memshell-extension-fixture\"); }\n"
                + "  public void modify(MemShellResult result) { }\n"
                + "}\n";
    }

    private static String brokenProbeExtensionSource(String packageName) {
        return "package " + packageName + ";\n"
                + "import com.reajason.javaweb.probe.*;\n"
                + "import com.reajason.javaweb.probe.spi.*;\n"
                + "@ProbeShellResultExtensionMeta(id=\"BrokenProbeExtension\")\n"
                + "public class BrokenProbeExtension implements ProbeShellResultExtension {\n"
                + "  public BrokenProbeExtension() { throw new IllegalStateException(\"broken-probe-extension-fixture\"); }\n"
                + "  public void modify(ProbeShellResult result) { }\n"
                + "}\n";
    }
}
