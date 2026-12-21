package com.reajason.javaweb.desktop.memshell.ui.panel.probe;

import com.reajason.javaweb.desktop.memshell.controller.ProbeShellFormController;
import com.reajason.javaweb.desktop.memshell.model.SleepRuleFormState;
import com.reajason.javaweb.desktop.memshell.service.ConfigCatalogService;
import com.reajason.javaweb.desktop.memshell.validation.ProbeShellValidator;
import com.reajason.javaweb.probe.ProbeShellResult;
import com.reajason.javaweb.probe.ProbeShellResultExtensionRegistry;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtension;
import com.reajason.javaweb.probe.spi.ProbeShellResultExtensionMeta;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sleep 动态规则行必须在 EDT 上重建、响应按钮并绑定行级校验。 */
class ProbeMainConfigPanelTest {

    @Test
    void sleepRuleRowsCanBeAddedMovedAndRemoved() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ProbeShellFormController controller = controller();
            controller.setProbeMethod("Sleep");
            ProbeMainConfigPanel[] holder = new ProbeMainConfigPanel[1];
            ProbeMainConfigPanel panel = new ProbeMainConfigPanel(controller, () -> holder[0].refreshFromController());
            holder[0] = panel;
            panel.refreshFromController();

            JButton add = button(panel, "+ 添加服务", 0);
            assertTrue(add.isEnabled());
            add.doClick();
            assertEquals(2, controller.getState().getSleepRules().size());
            assertEquals("Tomcat", controller.getState().getSleepRules().get(0).getServer());
            assertEquals("Jetty", controller.getState().getSleepRules().get(1).getServer());

            button(panel, "下移规则", 0).doClick();
            assertEquals("Jetty", controller.getState().getSleepRules().get(0).getServer());
            assertEquals("Tomcat", controller.getState().getSleepRules().get(1).getServer());

            button(panel, "删除", 0).doClick();
            assertEquals(1, controller.getState().getSleepRules().size());
            assertEquals("Tomcat", controller.getState().getSleepRules().get(0).getServer());
            assertFalse(button(panel, "删除", 0).isEnabled(), "最后一条规则不能删除");
        });
    }

    @Test
    void sleepValidationErrorsMapToTheirRuleInputs() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ProbeShellFormController controller = controller();
            controller.setProbeMethod("Sleep");
            controller.setSleepRules(Arrays.asList(
                    new SleepRuleFormState("Tomcat", "5"),
                    new SleepRuleFormState("Jetty", "abc")));
            ProbeMainConfigPanel panel = new ProbeMainConfigPanel(controller, () -> { });
            panel.refreshFromController();

            ProbeShellValidator.Result validation = controller.validate();
            Map<String, String> errors = validation.getFieldErrors();
            assertTrue(errors.containsKey("sleepRules[1].seconds"));
            panel.applyValidationErrors(errors);

            JComponent seconds = panel.validationFocusTarget("sleepRules[1].seconds");
            assertNotNull(seconds);
            assertTrue(seconds instanceof JTextField);
            assertEquals("abc", ((JTextField) seconds).getText());
            assertEquals("error", seconds.getClientProperty("JComponent.outline"));
            assertSame(button(panel, "+ 添加服务", 0), panel.validationFocusTarget("sleepRules"));
        });
    }

    @Test
    void dynamicExtensionCheckboxReflectsAndUpdatesController() throws Exception {
        ProbeShellResultExtensionRegistry registry = ProbeShellResultExtensionRegistry.getInstance();
        registry.reset();
        try {
            registry.register(new PanelExtension());
            SwingUtilities.invokeAndWait(() -> {
                ProbeShellFormController controller = controller();
                ProbeMainConfigPanel panel = new ProbeMainConfigPanel(controller, () -> { });
                panel.refreshFromController();

                JCheckBox box = checkBox(panel, "Panel Probe Extension");
                assertNotNull(box);
                assertFalse(box.isSelected());
                box.doClick();
                assertTrue(controller.isBytecodeExtensionEnabled("panel-probe-extension"));

                controller.setBytecodeExtension("panel-probe-extension", false);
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

    @ProbeShellResultExtensionMeta(id = "panel-probe-extension", label = "Panel Probe Extension")
    static class PanelExtension implements ProbeShellResultExtension {
        @Override
        public void modify(ProbeShellResult result) {
        }
    }

    private static ProbeShellFormController controller() {
        return new ProbeShellFormController(new ConfigCatalogService(), new ProbeShellValidator());
    }

    private static JButton button(Container root, String text, int index) {
        List<JButton> matches = new ArrayList<JButton>();
        collectButtons(root, text, matches);
        assertTrue(matches.size() > index, "找不到按钮 " + text + "[" + index + "]");
        return matches.get(index);
    }

    private static void collectButtons(Container parent, String text, List<JButton> matches) {
        for (Component component : parent.getComponents()) {
            if (component instanceof JButton) {
                JButton button = (JButton) component;
                if (text.equals(button.getText()) || text.equals(button.getToolTipText())) {
                    matches.add(button);
                }
            }
            if (component instanceof Container) {
                collectButtons((Container) component, text, matches);
            }
        }
    }
}
