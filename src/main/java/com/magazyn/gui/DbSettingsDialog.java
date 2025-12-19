package com.magazyn.gui;

import com.magazyn.utils.OracleConnectionManager;
import com.magazyn.utils.SettingsManager;

import javax.swing.*;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

public class DbSettingsDialog extends JDialog {

    private JComboBox<String> comboSchema;
    private JComboBox<String> comboPackage;
    private JCheckBox chkUsePackage;
    private JButton btnReloadSchema;
    private JButton btnReloadPackage;
    private JButton btnSave;
    private JButton btnCancel;

    public DbSettingsDialog(Frame owner) {
        super(owner, "Ustawienia bazy (Schema / Pakiet)", true); // modal
        initUI();
        loadInitialValuesFromSettings();
        setMinimumSize(new Dimension(520, 220));
        setLocationRelativeTo(owner);
    }

    private void initUI() {
        comboSchema = new JComboBox<>();
        comboPackage = new JComboBox<>();
        chkUsePackage = new JCheckBox("Użyj pakietu");

// Ikonki: kompaktowe przyciski bez tekstu
        btnReloadSchema = createIconButton("/icons/refresh.png", 24, 24);
        btnReloadPackage = createIconButton("/icons/refresh.png", 24, 24);
        btnReloadSchema.setToolTipText("Odśwież listę schematów");
        btnReloadPackage.setToolTipText("Odśwież listę pakietów dla wybranego schematu");

        btnSave = new JButton("Zapisz");
        btnCancel = new JButton("Anuluj");

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 10, 8, 10);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        // Row 0: Schema + reload
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 0;
        form.add(new JLabel("Schema:"), gbc);
        gbc.gridx = 1;
        gbc.gridy = 0;
        gbc.weightx = 1.0;
        form.add(comboSchema, gbc);
        gbc.gridx = 2;
        gbc.gridy = 0;
        gbc.weightx = 0;
        form.add(btnReloadSchema, gbc);

        // Row 1: Use package checkbox
        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.gridwidth = 3;
        gbc.weightx = 1.0;
        form.add(chkUsePackage, gbc);
        gbc.gridwidth = 1;

        // Row 2: Package + reload
        gbc.gridx = 0;
        gbc.gridy = 2;
        gbc.weightx = 0;
        form.add(new JLabel("Pakiet:"), gbc);
        gbc.gridx = 1;
        gbc.gridy = 2;
        gbc.weightx = 1.0;
        form.add(comboPackage, gbc);
        gbc.gridx = 2;
        gbc.gridy = 2;
        gbc.weightx = 0;
        form.add(btnReloadPackage, gbc);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(btnSave);
        buttons.add(btnCancel);

        setLayout(new BorderLayout());
        add(form, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);

        // Listeners
        btnReloadSchema.addActionListener(e -> reloadSchemas());
        btnReloadPackage.addActionListener(e -> reloadPackages());
        chkUsePackage.addActionListener(e -> updatePackageEnablement());

        btnSave.addActionListener(e -> onSave());
        btnCancel.addActionListener(e -> onCancel());

        // Initial data load
        reloadSchemas();
    }

    private void loadInitialValuesFromSettings() {
        String lastSchema = SettingsManager.getLastSchema();
        String lastPackage = SettingsManager.getLastPackage();
        boolean usePackage = SettingsManager.isUsePackage();

        if (lastSchema == null || lastSchema.isBlank()) {
            lastSchema = "BAZA_BPSC";
        }
        if (lastPackage == null || lastPackage.isBlank()) {
            lastPackage = "RATIO_MRP05";
        }

        chkUsePackage.setSelected(usePackage);

        // >>> FINALNE KOPIE dla lambdy
        final String schemaVal = lastSchema;
        final String packageVal = lastPackage;

        SwingUtilities.invokeLater(() -> {
            setComboSelection(comboSchema, schemaVal);
            updatePackageEnablement();
            reloadPackages(); // po ustawieniu schematu
            if (chkUsePackage.isSelected()) {
                setComboSelection(comboPackage, packageVal);
            }
        });
    }

    private void updatePackageEnablement() {
        boolean enabled = chkUsePackage.isSelected();
        comboPackage.setEnabled(enabled);
        btnReloadPackage.setEnabled(enabled);
    }

    private void onSave() {
        String schema = (String) comboSchema.getSelectedItem();
        if (schema == null || schema.isBlank()) {
            JOptionPane.showMessageDialog(this, "Wybierz schemat.", "Uwaga", JOptionPane.WARNING_MESSAGE);
            return;
        }
        boolean usePkg = chkUsePackage.isSelected();
        String pkg = (usePkg && comboPackage.isEnabled())
                ? (String) comboPackage.getSelectedItem()
                : null;

        SettingsManager.setLastSchema(schema);
        SettingsManager.setUsePackage(usePkg);
        if (usePkg && pkg != null && !pkg.isBlank()) {
            SettingsManager.setLastPackage(pkg);
        }

        dispose();
    }

    private void onCancel() {
        dispose();
    }

    private void reloadSchemas() {
        try {
            List<String> schemas = listSchemas();
            fillCombo(comboSchema, schemas);
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this, "Błąd odświeżania schematów: " + ex.getMessage(), "Błąd", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void reloadPackages() {
        try {
            String owner = (String) comboSchema.getSelectedItem();
            if (owner == null || owner.isBlank()) {
                fillCombo(comboPackage, new ArrayList<>());
                return;
            }
            List<String> pkgs = listPackages(owner);
            fillCombo(comboPackage, pkgs);
        } catch (Exception ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this, "Błąd odświeżania pakietów: " + ex.getMessage(), "Błąd", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void fillCombo(JComboBox<String> combo, List<String> items) {
        DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
        for (String s : items) {
            model.addElement(s);
        }
        combo.setModel(model);
    }

    private void setComboSelection(JComboBox<String> combo, String value) {
        if (value == null) {
            return;
        }
        ComboBoxModel<String> model = combo.getModel();
        for (int i = 0; i < model.getSize(); i++) {
            String it = model.getElementAt(i);
            if (it != null && it.equalsIgnoreCase(value)) {
                combo.setSelectedIndex(i);
                return;
            }
        }
        // type erasure -> nie sprawdzamy generyka w instanceof
        if (model instanceof DefaultComboBoxModel) {
            @SuppressWarnings("unchecked")
            DefaultComboBoxModel<String> dm = (DefaultComboBoxModel<String>) model;
            dm.addElement(value);
            combo.setSelectedItem(value);
        }
    }

    private ImageIcon loadIcon(String path) {
        try {
            java.net.URL url = getClass().getResource(path);
            return (url != null) ? new ImageIcon(url) : null;
        } catch (Exception e) {
            return null;
        }
    }

private JButton createIconButton(String resourcePath, int w, int h) {
    ImageIcon icon = loadIconScaled(resourcePath, Math.max(16, w - 8), Math.max(16, h - 8));
    JButton b = new JButton(icon);
    b.setText(null);
    b.setPreferredSize(new Dimension(w, h));
    b.setMinimumSize(new Dimension(w, h));
    b.setMaximumSize(new Dimension(w, h));
    b.setFocusPainted(false);
    b.setContentAreaFilled(false);    // płaski przycisk; jeśli chcesz wypełnienie, ustaw true
    b.setBorderPainted(true);         // ramka, żeby widać było obszar kliknięcia
    b.setMargin(new Insets(0, 0, 0, 0));
    b.setIconTextGap(0);
    b.setFocusable(false);
    return b;
}

private ImageIcon loadIconScaled(String path, int targetW, int targetH) {
    try {
        java.net.URL url = getClass().getResource(path);
        if (url == null) return null;
        ImageIcon base = new ImageIcon(url);
        if (base.getIconWidth() <= 0 || base.getIconHeight() <= 0) return base;
        int w = base.getIconWidth();
        int h = base.getIconHeight();
        // Zachowanie proporcji
        float scale = Math.min((float) targetW / w, (float) targetH / h);
        int newW = Math.max(1, Math.round(w * scale));
        int newH = Math.max(1, Math.round(h * scale));
        Image scaled = base.getImage().getScaledInstance(newW, newH, Image.SCALE_SMOOTH);
        return new ImageIcon(scaled);
    } catch (Exception e) {
        return null;
    }
}

    // ================== DB helpers (read-only) ==================
    private List<String> listSchemas() throws Exception {
        String sql = "SELECT USERNAME FROM ALL_USERS ORDER BY USERNAME";
        List<String> out = new ArrayList<>();
        try (Connection conn = OracleConnectionManager.getConnection(); PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
        }
        return out;
    }

    private List<String> listPackages(String owner) throws Exception {
        String sql = "SELECT OBJECT_NAME FROM ALL_OBJECTS WHERE OWNER = ? AND OBJECT_TYPE = 'PACKAGE' ORDER BY OBJECT_NAME";
        List<String> out = new ArrayList<>();
        try (Connection conn = OracleConnectionManager.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, owner.toUpperCase());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getString(1));
                }
            }
        }
        return out;
    }
}
