package com.reajason.javaweb.desktop.memshell.ui.panel.probe;

import com.reajason.javaweb.desktop.memshell.controller.ProbeShellFormController;
import com.reajason.javaweb.desktop.memshell.model.ProbeShellFormState;
import com.reajason.javaweb.desktop.memshell.model.SleepRuleFormState;
import com.reajason.javaweb.desktop.memshell.ui.ObfuscationOptionsDialog;
import com.reajason.javaweb.desktop.memshell.ui.panel.VisibleCardLayout;
import com.reajason.javaweb.desktop.memshell.util.SwingUiUtil;
import com.reajason.javaweb.probe.ProbeShellResultExtensionRegistry;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import java.awt.Component;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 探测马配置：探测方式/JRE 两下拉 + 探测内容 + 方式相关条件行（目标服务/DNSLog 域名/休眠服务）
 * + 内容相关条件行（参数名/命令模板/回显头名/休眠秒数）+ 探测马类名 + 六个开关。
 * 方式相关行用 {@link VisibleCardLayout} 卡片切换，高度随当前卡片收紧；
 * 内容相关行共用一张参数卡，命令模板行按内容显隐（hidemode 3 不占位）。
 */
public class ProbeMainConfigPanel extends JPanel {
    private final ProbeShellFormController controller;
    private final Runnable refreshAll;
    private boolean updating;

    private final JComboBox<String> methodCombo = new JComboBox<String>();
    private final JComboBox<String> targetJdkCombo = new JComboBox<String>();
    private final JComboBox<String> serverCombo = new JComboBox<String>();
    private final JComboBox<String> contentCombo = new JComboBox<String>();
    private final JTextField hostField = new JTextField();
    private final JTextField reqParamNameField = new JTextField();
    private final JTextField commandTemplateField = new JTextField();
    private final JTextField respHeaderNameField = new JTextField();
    private final JTextField shellClassNameField = new JTextField();

    private final JCheckBox debugCheck = new JCheckBox("调试模式");
    private final JCheckBox bypassCheck = new JCheckBox("绕过模块限制");
    private final JCheckBox lambdaCheck = new JCheckBox("Lambda 类名后缀");
    private final JCheckBox shrinkCheck = new JCheckBox("缩小字节码");
    private final JCheckBox staticInitCheck = new JCheckBox("静态初始化");
    private final JCheckBox obfuscationCheck = new JCheckBox("代码混淆");
    private final javax.swing.JTextArea obfuscationOptionsArea = new javax.swing.JTextArea(4, 20);
    private JPanel obfuscationOptionsRow;

    private final JPanel methodCardPanel = new JPanel(new VisibleCardLayout());
    private final JPanel contentCardPanel = new JPanel(new VisibleCardLayout());
    private final JPanel sleepRulesPanel = new JPanel(new MigLayout("insets 0, fillx, gapy 4, wrap 1", "[grow,fill]", "[]"));
    private final JButton addSleepRuleButton = new JButton("+ 添加服务");
    private final Map<String, JComponent> sleepRuleFields = new LinkedHashMap<String, JComponent>();
    private final Map<String, JCheckBox> extensionChecks = new LinkedHashMap<String, JCheckBox>();
    private JPanel commandTemplateRow;
    private JPanel respHeaderNameRow;

    public ProbeMainConfigPanel(ProbeShellFormController controller, Runnable refreshAll) {
        this.controller = controller;
        this.refreshAll = refreshAll;
        setLayout(new MigLayout("insets 8, fillx, gapx 8, gapy 4, wrap 2", "[sg col,grow,fill][sg col,grow,fill]", "[]4[]"));
        setBorder(BorderFactory.createTitledBorder("探测马配置"));

        add(labeled("探测方式", methodCombo), "growx");
        add(labeled("JRE 版本", targetJdkCombo), "growx");

        // 方式相关行（左列卡片）：ResponseBody/ResponseHeader → 目标服务；DNSLog → 域名
        methodCardPanel.add(labeled("目标服务", serverCombo), "ResponseBody");
        methodCardPanel.add(labeled("DNSLog 域名", hostField), "DNSLog");
        methodCardPanel.add(new JPanel(), "Sleep");
        add(methodCardPanel, "growx");
        add(labeled("探测内容", contentCombo), "growx");

        // 内容相关行（整行卡片）：参数名（+命令模板）/ 有序 Sleep 规则 / 无
        contentCardPanel.add(buildParamCard(), "param");
        contentCardPanel.add(sleepRulesPanel, "sleepRules");
        contentCardPanel.add(new JPanel(), "none");
        add(contentCardPanel, "span 2, growx, wrap");

        respHeaderNameRow = labeled("响应头名称（可选）", respHeaderNameField);
        add(respHeaderNameRow, "span 2, growx, wrap, hidemode 3");

        shellClassNameField.putClientProperty("JTextField.placeholderText", "留空则随机生成");
        add(labeled("探测马类名", shellClassNameField), "span 2, growx, wrap");

        // 开关行与混淆参数整体缩进到表单输入框列，和上方字段左对齐
        JPanel togglePanel = new JPanel(new MigLayout(
                "insets 0 " + SwingUiUtil.FIELD_COLUMN_INSET + " 0 0, gapx 12, gapy 2",
                "[][][][][][]push", "[]"));
        togglePanel.add(debugCheck);
        togglePanel.add(bypassCheck);
        togglePanel.add(lambdaCheck);
        togglePanel.add(shrinkCheck);
        togglePanel.add(staticInitCheck);
        togglePanel.add(obfuscationCheck);
        add(togglePanel, "span 2, growx, wrap");

        if (!controller.getResultExtensions().isEmpty()) {
            JPanel extensionPanel = new JPanel(new MigLayout(
                    "insets 0 " + SwingUiUtil.FIELD_COLUMN_INSET + " 0 0, gapx 12, gapy 2, wrap 4",
                    "[]"));
            for (ProbeShellResultExtensionRegistry.Descriptor descriptor : controller.getResultExtensions()) {
                String label = descriptor.getLabel() == null || descriptor.getLabel().trim().isEmpty()
                        ? descriptor.getId() : descriptor.getLabel();
                JCheckBox checkBox = new JCheckBox(label);
                if (descriptor.getDescription() != null && !descriptor.getDescription().trim().isEmpty()) {
                    checkBox.setToolTipText(descriptor.getDescription());
                }
                checkBox.addActionListener(e -> controller.setBytecodeExtension(
                        descriptor.getId(), checkBox.isSelected()));
                extensionChecks.put(descriptor.getId(), checkBox);
                extensionPanel.add(checkBox);
            }
            add(extensionPanel, "span 2, growx, wrap");
        }

        obfuscationOptionsArea.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12));
        obfuscationOptionsArea.setToolTipText("每行一条 key=value，覆盖 STRONG 基线默认值，如 enableXOR=false");
        // 混淆参数按普通表单行排列：标签在输入框左侧，输入框与上方字段左对齐；"?" 按钮弹出参数参考
        obfuscationOptionsRow = SwingUiUtil.labeled("混淆参数", new JScrollPane(obfuscationOptionsArea),
                ObfuscationOptionsDialog.createHelpButton());
        add(obfuscationOptionsRow, "span 2, growx, wrap, hidemode 3");

        hostField.putClientProperty("JTextField.placeholderText", "如 xxx.dnslog.cn");
        reqParamNameField.putClientProperty("JTextField.placeholderText", "留空则随机生成");
        commandTemplateField.putClientProperty("JTextField.placeholderText", "如 sh -c {command}，留空则直接执行");
        respHeaderNameField.putClientProperty("JTextField.placeholderText", "留空则随机生成（X- 前缀）");

        debugCheck.setToolTipText("输出调试日志");
        bypassCheck.setToolTipText("绕过模块系统限制（自动勾选），适用于 JDK 9+");
        lambdaCheck.setToolTipText("Lambda 后缀可规避部分内存马查杀");
        shrinkCheck.setToolTipText("缩小生成字节码体积");
        staticInitCheck.setToolTipText("使用静态初始化触发探测逻辑");
        obfuscationCheck.setToolTipText("启用 class-obf 字节码混淆（STRONG 基线），勾选后可逐项覆盖参数");

        bindText(hostField, controller::setHost);
        bindText(reqParamNameField, controller::setReqParamName);
        bindText(commandTemplateField, controller::setCommandTemplate);
        bindText(respHeaderNameField, controller::setRespHeaderName);
        bindText(shellClassNameField, controller::setShellClassName);
        obfuscationOptionsArea.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            private void changed() {
                if (updating) return;
                controller.setObfuscationOptions(obfuscationOptionsArea.getText());
            }
        });

        addSleepRuleButton.addActionListener(e -> {
            if (updating) return;
            SwingUiUtil.clearFieldError(addSleepRuleButton);
            controller.addSleepRule();
            refreshAll.run();
        });
        methodCombo.addActionListener(e -> {
            if (updating) return;
            SwingUiUtil.clearFieldError(methodCombo);
            Object item = methodCombo.getSelectedItem();
            if (item != null) {
                controller.setProbeMethod(String.valueOf(item));
                refreshAll.run();
            }
        });
        contentCombo.addActionListener(e -> {
            if (updating) return;
            SwingUiUtil.clearFieldError(contentCombo);
            Object item = contentCombo.getSelectedItem();
            if (item != null) {
                controller.setProbeContent(String.valueOf(item));
                refreshAll.run();
            }
        });
        serverCombo.addActionListener(e -> {
            if (updating) return;
            SwingUiUtil.clearFieldError(serverCombo);
            Object item = serverCombo.getSelectedItem();
            if (item != null) controller.setServer(String.valueOf(item));
        });
        targetJdkCombo.addActionListener(e -> {
            if (updating) return;
            Object item = targetJdkCombo.getSelectedItem();
            if (item != null) {
                controller.setTargetJdkVersion(String.valueOf(item));
                refreshAll.run();
            }
        });

        debugCheck.addActionListener(e -> controller.setDebug(debugCheck.isSelected()));
        bypassCheck.addActionListener(e -> controller.setByPassJavaModule(bypassCheck.isSelected()));
        lambdaCheck.addActionListener(e -> controller.setLambdaSuffix(lambdaCheck.isSelected()));
        shrinkCheck.addActionListener(e -> controller.setShrink(shrinkCheck.isSelected()));
        staticInitCheck.addActionListener(e -> controller.setStaticInitialize(staticInitCheck.isSelected()));
        obfuscationCheck.addActionListener(e -> {
            controller.setObfuscation(obfuscationCheck.isSelected());
            refreshAll.run();
        });
    }

    /**
     * 参数卡：参数名恒显，命令模板仅 Command 内容可见（对齐 web probeshell/main-config-card）。
     * 文本组件只能有一个父容器，两张卡不能共享字段，故模板行用显隐而非独立卡片。
     */
    private JPanel buildParamCard() {
        JPanel card = new JPanel(new MigLayout("insets 0, fillx, gapy 4, wrap 1", "[grow,fill]", "[][]"));
        card.add(labeled("参数名（可选）", reqParamNameField), "growx");
        commandTemplateRow = labeled("命令模板（可选）", commandTemplateField);
        card.add(commandTemplateRow, "growx, hidemode 3");
        return card;
    }

    public void refreshFromController() {
        ProbeShellFormState s = controller.getState();
        updating = true;
        try {
            setComboItems(methodCombo, controller.getProbeMethods(), s.getProbeMethod());
            setComboItems(serverCombo, controller.getResponseServers(), s.getServer());
            setComboItems(contentCombo, controller.getProbeContents(), s.getProbeContent());
            setJdkComboItems(s.getTargetJdkVersion());

            hostField.setText(s.getHost());
            reqParamNameField.setText(s.getReqParamName());
            commandTemplateField.setText(s.getCommandTemplate());
            respHeaderNameField.setText(s.getRespHeaderName());
            shellClassNameField.setText(s.getShellClassName());

            debugCheck.setSelected(s.isDebug());
            bypassCheck.setSelected(s.isByPassJavaModule());
            lambdaCheck.setSelected(s.isLambdaSuffix());
            shrinkCheck.setSelected(s.isShrink());
            staticInitCheck.setSelected(s.isStaticInitialize());
            obfuscationCheck.setSelected(s.isObfuscation());
            for (Map.Entry<String, JCheckBox> entry : extensionChecks.entrySet()) {
                entry.getValue().setSelected(controller.isBytecodeExtensionEnabled(entry.getKey()));
            }
            if (!s.getObfuscationOptions().equals(obfuscationOptionsArea.getText())) {
                obfuscationOptionsArea.setText(s.getObfuscationOptions());
            }
            obfuscationOptionsRow.setVisible(s.isObfuscation());
            refreshSleepRules(s);

            // ResponseHeader 与 ResponseBody 共用「目标服务」卡片
            String methodCard = "ResponseHeader".equals(s.getProbeMethod()) ? "ResponseBody" : s.getProbeMethod();
            ((VisibleCardLayout) methodCardPanel.getLayout()).show(methodCardPanel, methodCard);
            ((VisibleCardLayout) contentCardPanel.getLayout()).show(contentCardPanel, contentCard(s));
            commandTemplateRow.setVisible(isResponseMethod(s.getProbeMethod()) && "Command".equals(s.getProbeContent()));
            respHeaderNameRow.setVisible("ResponseHeader".equals(s.getProbeMethod()));
        } finally {
            updating = false;
        }
        revalidate();
        repaint();
    }

    /**
     * 内容相关卡片选择（对齐 web probeshell/main-config-card 的可见性规则）：
     * ResponseBody/ResponseHeader + Command/Bytecode/ScriptEngine → 参数卡；
     * Server + Unknown 中间件也要参数卡（BFS 遍历靠触发参数认出当前请求）；
     * Sleep + Server → 休眠秒数；其余无附加项。
     */
    private static String contentCard(ProbeShellFormState s) {
        String method = s.getProbeMethod();
        String content = s.getProbeContent();
        if (isResponseMethod(method)) {
            if ("Command".equals(content) || "Bytecode".equals(content) || "ScriptEngine".equals(content)) {
                return "param";
            }
            if ("Server".equals(content) && "Unknown".equals(s.getServer())) {
                return "param";
            }
            return "none";
        }
        if ("Sleep".equals(method) && "Server".equals(content)) {
            return "sleepRules";
        }
        return "none";
    }

    private static boolean isResponseMethod(String method) {
        return "ResponseBody".equals(method) || "ResponseHeader".equals(method);
    }

    private void refreshSleepRules(ProbeShellFormState state) {
        sleepRulesPanel.removeAll();
        sleepRuleFields.clear();

        JPanel heading = new JPanel(new MigLayout("insets 0, fillx", "[grow][]", "[]"));
        heading.add(new JLabel("休眠探测规则（按顺序匹配，首条命中后停止）"), "growx");
        heading.add(addSleepRuleButton);
        sleepRulesPanel.add(heading, "growx, wrap");
        addSleepRuleButton.setEnabled(state.getSleepRules().size() < controller.getSleepServers().size());

        for (int i = 0; i < state.getSleepRules().size(); i++) {
            final int index = i;
            SleepRuleFormState rule = state.getSleepRules().get(i);
            JComboBox<String> serverCombo = new JComboBox<String>();
            setComboItems(serverCombo, controller.getSleepServers(), rule.getServer());
            serverCombo.setToolTipText("识别结果包含该服务名时命中");
            JTextField secondsField = new JTextField(rule.getSeconds(), 6);
            secondsField.setToolTipText("命中后休眠秒数，必须为大于 0 的整数");
            sleepRuleFields.put("sleepRules[" + i + "].server", serverCombo);
            sleepRuleFields.put("sleepRules[" + i + "].seconds", secondsField);

            serverCombo.addActionListener(e -> {
                if (updating) return;
                SwingUiUtil.clearFieldError(serverCombo);
                Object item = serverCombo.getSelectedItem();
                if (item != null) controller.updateSleepRuleServer(index, String.valueOf(item));
            });
            bindText(secondsField, value -> controller.updateSleepRuleSeconds(index, value));

            JButton up = smallRuleButton("↑", "上移规则");
            JButton down = smallRuleButton("↓", "下移规则");
            JButton remove = smallRuleButton("删除", "删除该规则");
            up.setEnabled(i > 0);
            down.setEnabled(i < state.getSleepRules().size() - 1);
            remove.setEnabled(state.getSleepRules().size() > 1);
            up.addActionListener(e -> {
                controller.moveSleepRule(index, -1);
                refreshAll.run();
            });
            down.addActionListener(e -> {
                controller.moveSleepRule(index, 1);
                refreshAll.run();
            });
            remove.addActionListener(e -> {
                controller.removeSleepRule(index);
                refreshAll.run();
            });

            JPanel row = new JPanel(new MigLayout(
                    "insets 0, fillx, gapx 6, gapy 2, wrap 5", "[grow,fill][90!][][][]", "[]"));
            row.add(labeled("探测服务", serverCombo), "growx");
            row.add(labeled("秒数", secondsField), "w 90!");
            row.add(up, "aligny bottom");
            row.add(down, "aligny bottom");
            row.add(remove, "aligny bottom");
            sleepRulesPanel.add(row, "growx, wrap");
        }
        sleepRulesPanel.revalidate();
        sleepRulesPanel.repaint();
    }

    private static JButton smallRuleButton(String text, String tooltip) {
        JButton button = new JButton(text);
        button.setToolTipText(tooltip);
        button.setMargin(new java.awt.Insets(2, 6, 2, 6));
        return button;
    }

    /**
     * JRE 下拉显示 "Java 8 (52)" 标签，state 存原值。
     */
    private void setJdkComboItems(String selected) {
        List<String> options = controller.getCatalogService().getTargetJdkOptions();
        targetJdkCombo.removeAllItems();
        for (String option : options) {
            targetJdkCombo.addItem(option);
        }
        targetJdkCombo.setSelectedItem(selected);
        targetJdkCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value != null) {
                    setText(controller.getCatalogService().getTargetJdkLabel(String.valueOf(value)) + " (" + value + ")");
                }
                return this;
            }
        });
    }

    private JPanel labeled(String label, JComponent component) {
        return SwingUiUtil.labeled(label, component);
    }

    private void setComboItems(JComboBox<String> combo, List<String> items, String selected) {
        combo.removeAllItems();
        for (String item : items) {
            combo.addItem(item);
        }
        if (selected != null) {
            combo.setSelectedItem(selected);
        }
    }

    private void bindText(JTextField field, java.util.function.Consumer<String> setter) {
        field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            private void changed() {
                if (updating) return;
                SwingUiUtil.clearFieldError(field);
                setter.accept(field.getText());
            }
        });
    }

    /**
     * inline 校验：把属于本面板的字段错误标到对应行（红描边 + 行内红字）。
     */
    public void applyValidationErrors(Map<String, String> errors) {
        applyError(errors, "probeMethod", methodCombo);
        applyError(errors, "probeContent", contentCombo);
        applyError(errors, "server", serverCombo);
        applyError(errors, "respHeaderName", respHeaderNameField);
        applyError(errors, "host", hostField);
        applyError(errors, "sleepRules", addSleepRuleButton);
        for (Map.Entry<String, JComponent> entry : sleepRuleFields.entrySet()) {
            applyError(errors, entry.getKey(), entry.getValue());
        }
    }

    private void applyError(Map<String, String> errors, String field, JComponent component) {
        String message = errors.get(field);
        if (message != null) {
            SwingUiUtil.setFieldError(component, message);
        }
    }

    /**
     * 校验失败时焦点跳转目标；字段不属于本面板返回 null。
     */
    public JComponent validationFocusTarget(String field) {
        if ("probeMethod".equals(field)) return methodCombo;
        if ("probeContent".equals(field)) return contentCombo;
        if ("server".equals(field)) return serverCombo;
        if ("respHeaderName".equals(field)) return respHeaderNameField;
        if ("host".equals(field)) return hostField;
        if ("sleepRules".equals(field)) return addSleepRuleButton;
        return sleepRuleFields.get(field);
    }
}
