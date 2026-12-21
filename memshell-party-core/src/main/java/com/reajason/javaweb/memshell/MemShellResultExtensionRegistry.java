package com.reajason.javaweb.memshell;

import com.reajason.javaweb.GenerationException;
import com.reajason.javaweb.InvalidInputException;
import com.reajason.javaweb.memshell.config.ShellConfig;
import com.reajason.javaweb.memshell.spi.MemShellResultExtension;
import com.reajason.javaweb.memshell.spi.MemShellResultExtensionMeta;
import org.objectweb.asm.ClassReader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Registry for {@link MemShellResultExtension} SPI implementations.
 * <p>
 * Extensions are discovered from {@code ServiceLoader}, de-duplicated by id, ordered by
 * {@code order + id}, and applied in place to the final {@link MemShellResult} after it is built.
 */
public final class MemShellResultExtensionRegistry {

    private static final MemShellResultExtensionRegistry INSTANCE = new MemShellResultExtensionRegistry();

    private final Map<String, Registered> byId = new LinkedHashMap<String, Registered>();
    private final List<Registered> ordered = new CopyOnWriteArrayList<Registered>();
    private final List<Descriptor> descriptors = new CopyOnWriteArrayList<Descriptor>();
    private final List<String> loadErrors = new CopyOnWriteArrayList<String>();
    private volatile boolean initialized = false;

    private MemShellResultExtensionRegistry() {
    }

    public static MemShellResultExtensionRegistry getInstance() {
        return INSTANCE;
    }

    public synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        for (MemShellResultExtension extension : SpiLoader.load(MemShellResultExtension.class, loadErrors)) {
            register(extension);
        }
    }

    /**
     * Test / embedded-host registration. Duplicate ids keep the first registration.
     */
    public synchronized void register(MemShellResultExtension extension) {
        if (extension == null) {
            return;
        }
        Class<?> type = extension.getClass();
        MemShellResultExtensionMeta meta = type.getAnnotation(MemShellResultExtensionMeta.class);
        if (meta == null || isBlank(meta.id())) {
            loadErrors.add("MemShellResultExtension 缺少 @MemShellResultExtensionMeta 或 id 为空: " + type.getName());
            return;
        }
        String id = meta.id().trim();
        Registered existing = byId.get(id);
        if (existing != null) {
            loadErrors.add("MemShellResultExtension 重名: " + id + " ("
                    + existing.extension.getClass().getName() + " / " + type.getName() + ")，保留先注册项");
            return;
        }
        String label = isBlank(meta.label()) ? id : meta.label().trim();
        Registered registered = new Registered(id, meta.order(), label,
                meta.description() == null ? "" : meta.description(), meta.defaultEnabled(), extension);
        byId.put(id, registered);
        ordered.add(registered);
        ordered.sort(Comparator.comparingInt((Registered r) -> r.order)
                .thenComparing(r -> r.id)
                .thenComparing(r -> r.extension.getClass().getName()));
        descriptors.clear();
        for (Registered r : ordered) {
            descriptors.add(new Descriptor(r.id, r.label, r.description, r.order, r.defaultEnabled));
        }
    }

    public synchronized void reset() {
        byId.clear();
        ordered.clear();
        descriptors.clear();
        loadErrors.clear();
        initialized = false;
    }

    public List<Descriptor> listDescriptors() {
        init();
        return Collections.unmodifiableList(new ArrayList<Descriptor>(descriptors));
    }

    public List<String> getLoadErrors() {
        init();
        return Collections.unmodifiableList(new ArrayList<String>(loadErrors));
    }

    /**
     * Apply all enabled extensions to the result in deterministic order.
     * Unknown extension ids in {@code shellConfig.bytecodeExtensions} are rejected.
     */
    public void apply(MemShellResult result) {
        init();
        if (result == null) {
            return;
        }
        ShellConfig shellConfig = result.getShellConfig();
        Map<String, Boolean> config = shellConfig == null ? null : shellConfig.getBytecodeExtensions();
        if (config == null || config.isEmpty()) {
            return;
        }
        for (String id : config.keySet()) {
            if (!byId.containsKey(id)) {
                throw new InvalidInputException("Unknown MemShellResult extension: " + id);
            }
        }
        List<Registered> selected = new ArrayList<Registered>();
        for (Registered registered : ordered) {
            if (Boolean.TRUE.equals(config.get(registered.id))) {
                selected.add(registered);
            }
        }
        for (Registered registered : selected) {
            try {
                registered.extension.modify(result);
            } catch (InvalidInputException e) {
                throw new InvalidInputException("MemShellResult extension " + registered.id + " failed: "
                        + e.getMessage(), e);
            } catch (GenerationException e) {
                throw new GenerationException("MemShellResult extension " + registered.id + " failed: "
                        + e.getMessage(), e);
            } catch (RuntimeException | LinkageError e) {
                throw new GenerationException("MemShellResult extension " + registered.id + " failed: "
                        + SpiLoader.message(e), e);
            }
            result.refreshDerivedFields();
            validateResult(result, registered.id);
        }
    }

    private static void validateResult(MemShellResult result, String extensionId) {
        validateClass(result.getShellBytes(), result.getShellClassName(), "shell", extensionId);
        if (result.getHelperBytes() != null) {
            validateClass(result.getHelperBytes(), result.getHelperClassName(), "helper", extensionId);
        }
        validateClass(result.getInjectorBytes(), result.getInjectorClassName(), "injector", extensionId);
        Map<String, byte[]> innerClasses = result.getInjectorInnerClassBytes();
        if (innerClasses != null) {
            for (Map.Entry<String, byte[]> entry : innerClasses.entrySet()) {
                byte[] bytes = entry.getValue();
                if (bytes == null) {
                    throw new GenerationException("MemShellResult extension " + extensionId
                            + " produced null bytecode for inner class " + entry.getKey());
                }
                try {
                    new ClassReader(bytes);
                } catch (RuntimeException e) {
                    throw new GenerationException("MemShellResult extension " + extensionId
                            + " produced invalid bytecode for inner class " + entry.getKey() + ": "
                            + SpiLoader.message(e), e);
                }
            }
        }
    }

    private static void validateClass(byte[] bytes, String expectedClassName, String role, String extensionId) {
        if (bytes == null) {
            throw new GenerationException("MemShellResult extension " + extensionId
                    + " produced null " + role + " bytecode");
        }
        String actualClassName;
        try {
            actualClassName = new ClassReader(bytes).getClassName().replace('/', '.');
        } catch (RuntimeException e) {
            throw new GenerationException("MemShellResult extension " + extensionId
                    + " produced invalid " + role + " bytecode: " + SpiLoader.message(e), e);
        }
        if (!isBlank(expectedClassName) && !expectedClassName.equals(actualClassName)) {
            throw new GenerationException("MemShellResult extension " + extensionId
                    + " changed " + role + " class name to " + actualClassName
                    + " but result still declares " + expectedClassName);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static final class Registered {
        private final String id;
        private final int order;
        private final String label;
        private final String description;
        private final boolean defaultEnabled;
        private final MemShellResultExtension extension;

        private Registered(String id, int order, String label, String description,
                           boolean defaultEnabled, MemShellResultExtension extension) {
            this.id = id;
            this.order = order;
            this.label = label;
            this.description = description;
            this.defaultEnabled = defaultEnabled;
            this.extension = extension;
        }
    }

    /**
     * UI metadata for a MemShellResult extension checkbox.
     */
    public static final class Descriptor {
        private final String id;
        private final String label;
        private final String description;
        private final int order;
        private final boolean defaultEnabled;

        public Descriptor(String id, String label, String description, int order, boolean defaultEnabled) {
            this.id = id;
            this.label = label;
            this.description = description;
            this.order = order;
            this.defaultEnabled = defaultEnabled;
        }

        public String getId() {
            return id;
        }

        public String getLabel() {
            return label;
        }

        public String getDescription() {
            return description;
        }

        public int getOrder() {
            return order;
        }

        public boolean isDefaultEnabled() {
            return defaultEnabled;
        }
    }
}
