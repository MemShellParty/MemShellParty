package com.reajason.javaweb.desktop.memshell.ui.panel;

import com.reajason.javaweb.desktop.memshell.controller.MemShellFormController;
import com.reajason.javaweb.desktop.memshell.service.ConfigCatalogService;
import com.reajason.javaweb.desktop.memshell.validation.MemShellValidator;
import com.reajason.javaweb.memshell.MemShellResult;
import com.reajason.javaweb.memshell.MemShellResultExtensionRegistry;
import com.reajason.javaweb.memshell.spi.MemShellResultExtension;
import com.reajason.javaweb.memshell.spi.MemShellResultExtensionMeta;
import org.junit.jupiter.api.Test;

import javax.swing.JCheckBox;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainConfigPanelTest {

    @Test
    void dynamicExtensionCheckboxReflectsAndUpdatesController() throws Exception {
        MemShellResultExtensionRegistry registry = MemShellResultExtensionRegistry.getInstance();
        registry.reset();
        try {
            registry.register(new PanelExtension());
            SwingUtilities.invokeAndWait(() -> {
                MemShellFormController controller =
                        new MemShellFormController(new ConfigCatalogService(), new MemShellValidator());
                MainConfigPanel panel = new MainConfigPanel(controller, () -> { });
                panel.refreshFromController();

                JCheckBox box = checkBox(panel, "Panel MemShell Extension");
                assertNotNull(box);
                assertFalse(box.isSelected());
                box.doClick();
                assertTrue(controller.isBytecodeExtensionEnabled("panel-memshell-extension"));

                controller.setBytecodeExtension("panel-memshell-extension", false);
                panel.refreshFromController();
                assertFalse(box.isSelected());
            });
        } finally {
            registry.reset();
        }
    }

    private static JCheckBox checkBox(Container root, String text) {
        for (Component component : root.getComponents()) {
            if (component instanceof JCheckBox && text.equals(((JCheckBox) component).getText())) {
                return (JCheckBox) component;
            }
            if (component instanceof Container) {
                JCheckBox found = checkBox((Container) component, text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @MemShellResultExtensionMeta(id = "panel-memshell-extension", label = "Panel MemShell Extension")
    static class PanelExtension implements MemShellResultExtension {
        @Override
        public void modify(MemShellResult result) {
        }
    }
}
