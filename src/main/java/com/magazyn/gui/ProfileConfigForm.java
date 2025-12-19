package com.magazyn.gui;

import com.magazyn.utils.JsonProfileManager;
import com.magazyn.utils.OracleConnectionManager;
import com.magazyn.utils.OracleMetadataUtils;
import com.magazyn.gui.DbSettingsDialog;
import static com.magazyn.utils.OracleMetadataUtils.listFunctionParams;

import javax.swing.*;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.*;
import java.util.List;

public class ProfileConfigForm extends JFrame {

    // Listy kolumn (lewa/prawa) dla obu sekcji
    private JList<String> listAllDocs;
    private JList<String> listRequiredDocs;
    private JList<String> listAllPos;
    private JList<String> listRequiredPos;

    private JComboBox<String> comboProfiles;
    private JTextField txtProfileName;

    // Mapowania: parametr -> combo z kolumnami (nagłówek/pozycje)
    private Map<String, JComboBox<String>> paramNaglowekCombos = new LinkedHashMap<>();
    private Map<String, JComboBox<String>> paramPozycjeCombos = new LinkedHashMap<>();

    // znacznik, który panel przebudować (bez zmiany sygnatur metod)
    private enum PanelTarget {
        NAGLOWEK, POZYCJE
    }
    private PanelTarget lastPanelTarget = null;

    // Panele i comboboksy funkcji
    private JPanel naglowekPanelRef;
    private JPanel pozycjePanelRef;
    private JComboBox<String> comboFunctionsNaglowek;
    private JComboBox<String> comboFunctionsPozycje;

    // NOWE: comboboksy wyboru tabel (nagłówki/pozycje) z Oracle
    private JComboBox<String> comboHeaderTable;
    private JComboBox<String> comboPositionsTable;

    // NOWE: comboboksy wyboru kolumn wiążących (nagłówki/pozycje)
    private JComboBox<String> comboLinkColDocs;
    private JComboBox<String> comboLinkColPos;

    // NOWE: combobox wyboru parametru linkującego w podprogramie pozycji (ID nagłówka)
    private JComboBox<String> comboIdDokParamPozycje;

    // Bieżące nazwy tabel (elastycznie z profilu / wyboru w UI)
    private String headerTableName = "DOKUMENTY";
    private String positionsTableName = "POZYCJE_DOKUMENTOW"; // może być null, gdy BRAK
    private static final String DEFAULT_OWNER = "BAZA_BPSC";

    // „Białe listy” domyślnych nazw parametrów (tylko dla layoutu startowego)
    private final String[] naglowekParamsRef = {
        "in_data", "in_numer_zlecenia", "in_status", "in_rodzaj_dokumentu",
        "in_magazyn", "in_osoba", "in_uwagi", "in_magazyn_docelowy", "in_docelowe_mcs"
    };
    private final String[] pozycjeParamsRef = {
        "in_id_dok", "in_numer_zlecenia", "in_indeks_czesci", "in_ilosc",
        "in_nr_serii", "in_miejsce_skladowania", "in_docelowe_mcs"
    };

    public ProfileConfigForm() {
        setTitle("Konfiguracja profili");
        setSize(900, 700);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        initUI();
        loadProfiles();
    }

    private void initUI() {
        try (Connection conn = OracleConnectionManager.getConnection()) {
            System.out.println("Połączenie OK: " + conn);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Brak połączenia z Oracle: " + ex.getMessage());
        }

        JTabbedPane tabs = new JTabbedPane();
        // Tworzymy oba panele „list kolumn” – pierwszy przypiszemy do dokumentów, drugi do pozycji
        tabs.addTab("Dokumenty", createConfigPanel(headerTableName, true));
        tabs.addTab("Pozycje dokumentów", createConfigPanel(positionsTableName, false));
        tabs.addTab("Parametry procedury", createParamsPanel());

        comboProfiles = new JComboBox<>();
        txtProfileName = new JTextField(15);
        JButton btnSave = new JButton("Zapisz profil");
        JButton btnLoad = new JButton("Wczytaj profil");
        JButton btnCopy = new JButton("Kopiuj profil…");
        JButton btnDelete = new JButton("Usuń profil");
        JButton btnDbSettings = new JButton("Schema/Pakiet…");
        btnSave.addActionListener(e -> saveProfile());
        btnLoad.addActionListener(e -> loadProfile());
        btnDelete.addActionListener(e -> deleteProfile());
        btnCopy.addActionListener(e -> copyProfile());
        btnDbSettings.setToolTipText("Ustawienia globalne: schema i pakiet (zapisywane w settings.json)");
        btnDbSettings.addActionListener(e -> {
            DbSettingsDialog dlg = new DbSettingsDialog(this);
            dlg.setVisible(true);
        });

        JPanel bottomPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bottomPanel.add(new JLabel("Profil:"));
        bottomPanel.add(txtProfileName);
        bottomPanel.add(comboProfiles);
        bottomPanel.add(btnSave);
        bottomPanel.add(btnLoad);
        bottomPanel.add(btnCopy);
        bottomPanel.add(btnDelete);
        bottomPanel.add(btnDbSettings);

        add(tabs, BorderLayout.CENTER);
        add(bottomPanel, BorderLayout.SOUTH);
    }

    /**
     * @param tableName nazwa tabeli do wczytania kolumn (może być null ->
     * użyjemy domyślnej)
     * @param isHeaderPanel true => to panel dokumentów, false => panel pozycji
     */
    private JPanel createConfigPanel(String tableName, boolean isHeaderPanel) {
        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.fill = GridBagConstraints.BOTH;

        try {
            String tn = (tableName == null || tableName.isBlank())
                    ? (isHeaderPanel ? "DOKUMENTY" : "POZYCJE_DOKUMENTOW")
                    : tableName;

            // ===== Top pasek: wybór TABELI (z Oracle) =====
            JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT));
            if (isHeaderPanel) {
                comboHeaderTable = new JComboBox<>();
                loadTablesIntoCombo(comboHeaderTable);
                comboHeaderTable.setSelectedItem(tn);
                topBar.add(new JLabel("Tabela (nagłówki):"));
                topBar.add(comboHeaderTable);
            } else {
                comboPositionsTable = new JComboBox<>();
                loadTablesIntoCombo(comboPositionsTable);
                comboPositionsTable.addItem("BRAK");
                comboPositionsTable.setSelectedItem(tn);
                topBar.add(new JLabel("Tabela (pozycje):"));
                topBar.add(comboPositionsTable);
            }

            gbc.gridx = 0;
            gbc.gridy = 0;
            gbc.gridwidth = 3;
            gbc.weightx = 1;
            gbc.weighty = 0;
            panel.add(topBar, gbc);

            // ===== Listy kolumn (dostępne / wymagane) =====
            List<String> columns = OracleMetadataUtils.getTableColumns(tn);

            DefaultListModel<String> modelAll = new DefaultListModel<>();
            for (String col : columns) {
                modelAll.addElement(col);
            }
            JList<String> listAll = new JList<>(modelAll);

            DefaultListModel<String> modelRequired = new DefaultListModel<>();
            JList<String> listRequired = new JList<>(modelRequired);

            JScrollPane scrollAll = new JScrollPane(listAll);
            JScrollPane scrollRequired = new JScrollPane(listRequired);

            JButton btnAdd = new JButton(">>");
            JButton btnRemove = new JButton("<<");
            btnAdd.setPreferredSize(new Dimension(60, 30));
            btnRemove.setPreferredSize(new Dimension(60, 30));

            btnAdd.addActionListener(e -> moveSelected(listAll, listRequired));
            btnRemove.addActionListener(e -> moveSelected(listRequired, listAll));

            JPanel buttonPanel = new JPanel();
            buttonPanel.setLayout(new BoxLayout(buttonPanel, BoxLayout.Y_AXIS));
            buttonPanel.add(Box.createVerticalGlue());
            buttonPanel.add(btnAdd);
            buttonPanel.add(Box.createVerticalStrut(10));
            buttonPanel.add(btnRemove);
            buttonPanel.add(Box.createVerticalGlue());

            gbc.gridwidth = 1;
            gbc.weighty = 1;

            gbc.gridx = 0;
            gbc.gridy = 1;
            gbc.weightx = 0.45;
            panel.add(scrollAll, gbc);

            gbc.gridx = 1;
            gbc.weightx = 0.1;
            panel.add(buttonPanel, gbc);

            gbc.gridx = 2;
            gbc.weightx = 0.45;
            panel.add(scrollRequired, gbc);

            if (isHeaderPanel) {
                listAllDocs = listAll;
                listRequiredDocs = listRequired;
            } else {
                listAllPos = listAll;
                listRequiredPos = listRequired;
            }

            // ===== Dolny pasek: wybór KOLUMNY WIĄŻĄCEJ =====
            JPanel linkBar = new JPanel(new FlowLayout(FlowLayout.LEFT));
            if (isHeaderPanel) {
                comboLinkColDocs = new JComboBox<>();
                linkBar.add(new JLabel("Kolumna wiążąca (nagłówki):"));
                linkBar.add(comboLinkColDocs);
            } else {
                comboLinkColPos = new JComboBox<>();
                linkBar.add(new JLabel("Kolumna wiążąca (pozycje):"));
                linkBar.add(comboLinkColPos);
            }
            gbc.gridx = 0;
            gbc.gridy = 2;
            gbc.gridwidth = 3;
            gbc.weightx = 1;
            gbc.weighty = 0;
            panel.add(linkBar, gbc);

            // ===== Listenery tabel – elastycznie odśwież listy kolumn i linkujące combosy =====
            if (isHeaderPanel) {
                comboHeaderTable.addActionListener(e -> {
                    String t = (String) comboHeaderTable.getSelectedItem();
                    if (t != null && !t.isBlank()) {
                        headerTableName = t.trim().toUpperCase(Locale.ROOT);
                        refreshAllLists();
                    }
                });
            } else {
                comboPositionsTable.addActionListener(e -> {
                    String t = (String) comboPositionsTable.getSelectedItem();
                    if (t != null && !t.isBlank()) {
                        if ("BRAK".equalsIgnoreCase(t)) {
                            positionsTableName = null; // brak pozycji w tym profilu
                        } else {
                            positionsTableName = t.trim().toUpperCase(Locale.ROOT);
                        }
                        refreshAllLists();
                    }
                });
            }

            // Po inicjalizacji panelu – zasilić combosy kolumn wiążących z aktualnych list
            refreshLinkingCombos();

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd pobierania kolumn: " + ex.getMessage());
        }
        return panel;
    }

    private JPanel createParamsPanel() {
        JPanel panel = new JPanel(new BorderLayout());

        JPanel topPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));

        // === Funkcje (nagłówek/pozycje)
        comboFunctionsNaglowek = new JComboBox<>();
        comboFunctionsNaglowek.addItem("BRAK");
        comboFunctionsPozycje = new JComboBox<>();
        comboFunctionsPozycje.addItem("BRAK");

        try {
            List<String> funcs = OracleMetadataUtils.listOracleFunctions(DEFAULT_OWNER);
            for (String f : funcs) {
                comboFunctionsNaglowek.addItem(f);
                comboFunctionsPozycje.addItem(f);
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd pobierania funkcji Oracle: " + ex.getMessage());
        }

        topPanel.add(new JLabel("Funkcja nagłówka:"));
        topPanel.add(comboFunctionsNaglowek);
        topPanel.add(Box.createHorizontalStrut(12));
        topPanel.add(new JLabel("Funkcja pozycji:"));
        topPanel.add(comboFunctionsPozycje);

// w initUI(), po btnDelete:
        JButton btnRefreshFuncs = new JButton("Odśwież funkcje");
        btnRefreshFuncs.setToolTipText("Lista funkcji wg ustawień Schema/Pakiet (Settings)");
        btnRefreshFuncs.addActionListener(e -> refreshFunctionCombos());
        topPanel.add(btnRefreshFuncs);

        panel.add(topPanel, BorderLayout.NORTH);

        // === Panele parametrów
        JPanel paramsContainer = new JPanel(new GridLayout(1, 2));
        naglowekPanelRef = new JPanel(new GridBagLayout());
        naglowekPanelRef.setBorder(BorderFactory.createTitledBorder("Parametry nagłówka"));

        pozycjePanelRef = new JPanel(new GridBagLayout());
        pozycjePanelRef.setBorder(BorderFactory.createTitledBorder("Parametry pozycji"));

        initParamPanel(naglowekPanelRef, paramNaglowekCombos, naglowekParamsRef);
        initParamPanel(pozycjePanelRef, paramPozycjeCombos, pozycjeParamsRef);

        paramsContainer.add(naglowekPanelRef);
        paramsContainer.add(pozycjePanelRef);
        panel.add(paramsContainer, BorderLayout.CENTER);

        // === Pasek „Parametr linkujący (pozycje) → ID nagłówka”
        JPanel idLinkBar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        idLinkBar.add(new JLabel("Parametr linkujący (pozycje) → ID nagłówka:"));
        comboIdDokParamPozycje = new JComboBox<>();
        idLinkBar.add(comboIdDokParamPozycje);
        panel.add(idLinkBar, BorderLayout.SOUTH);

        // === Listenery funkcji
        comboFunctionsNaglowek.addActionListener(e -> {
            String fun = (String) comboFunctionsNaglowek.getSelectedItem();
            lastPanelTarget = PanelTarget.NAGLOWEK;
            if (fun != null && !"BRAK".equals(fun)) {
                rebuildParameterPanelForFunction(fun, naglowekPanelRef, pozycjePanelRef,
                        naglowekParamsRef, pozycjeParamsRef);
            } else {
                naglowekPanelRef.removeAll();
                paramNaglowekCombos.clear();
                initParamPanel(naglowekPanelRef, paramNaglowekCombos, naglowekParamsRef);
                updateParamCombos();
                naglowekPanelRef.revalidate();
                naglowekPanelRef.repaint();
            }
            refreshLinkingCombos();
        });

        comboFunctionsPozycje.addActionListener(e -> {
            String fun = (String) comboFunctionsPozycje.getSelectedItem();
            lastPanelTarget = PanelTarget.POZYCJE;
            if (fun != null && !"BRAK".equals(fun)) {
                rebuildParameterPanelForFunction(fun, naglowekPanelRef, pozycjePanelRef,
                        naglowekParamsRef, pozycjeParamsRef);

                // Zasilanie comboboxu parametrem linkującym (lista parametrów funkcji/procedury pozycji)
                comboIdDokParamPozycje.removeAllItems();
                try {
                    for (String p : OracleMetadataUtils.listFunctionParams(fun)) {
                        comboIdDokParamPozycje.addItem(p);
                    }
                    // UX: jeśli jest IN_ID_DOK -> ustaw domyślnie
                    for (int i = 0; i < comboIdDokParamPozycje.getItemCount(); i++) {
                        String item = comboIdDokParamPozycje.getItemAt(i);
                        if ("IN_ID_DOK".equalsIgnoreCase(item)) {
                            comboIdDokParamPozycje.setSelectedIndex(i);
                            break;
                        }
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, "Błąd pobierania parametrów pozycji: " + ex.getMessage());
                }
            } else {
                pozycjePanelRef.removeAll();
                paramPozycjeCombos.clear();
                initParamPanel(pozycjePanelRef, paramPozycjeCombos, pozycjeParamsRef);
                updateParamCombos();
                pozycjePanelRef.revalidate();
                pozycjePanelRef.repaint();

                comboIdDokParamPozycje.removeAllItems();
            }
            refreshLinkingCombos();
        });

        return panel;
    }

    private void initParamPanel(JPanel panel, Map<String, JComboBox<String>> comboMap, String[] params) {
        int row = 0;
        for (String param : params) {
            panel.add(new JLabel(param), grid(0, row));
            JComboBox<String> combo = new JComboBox<>();
            combo.addItem("BRAK");
            comboMap.put(param, combo);
            panel.add(combo, grid(1, row));
            row++;
        }
    }

    private void rebuildParameterPanelForFunction(String funName,
            JPanel naglowekPanel,
            JPanel pozycjePanel,
            String[] naglowekParams,
            String[] pozycjeParams) {
        try {
            List<String> params = listFunctionParams(funName);

            List<String> headerWhitelist = Arrays.asList(naglowekParams);
            List<String> positionWhitelist = Arrays.asList(pozycjeParams);

            if (lastPanelTarget == PanelTarget.NAGLOWEK) {
                naglowekPanel.removeAll();
                paramNaglowekCombos.clear();

                int rowNaglowek = 0;
                for (String p : params) {
                    if (headerWhitelist.contains(p)) {
                        JLabel lbl = new JLabel(p);
                        JComboBox<String> combo = new JComboBox<>();
                        combo.addItem("BRAK");
                        naglowekPanel.add(lbl, grid(0, rowNaglowek));
                        naglowekPanel.add(combo, grid(1, rowNaglowek));
                        paramNaglowekCombos.put(p, combo);
                        rowNaglowek++;
                    }
                }
                if (rowNaglowek == 0) {
                    for (String p : params) {
                        JLabel lbl = new JLabel(p);
                        JComboBox<String> combo = new JComboBox<>();
                        combo.addItem("BRAK");
                        naglowekPanel.add(lbl, grid(0, rowNaglowek));
                        naglowekPanel.add(combo, grid(1, rowNaglowek));
                        paramNaglowekCombos.put(p, combo);
                        rowNaglowek++;
                    }
                }

                updateParamCombos();
                naglowekPanel.revalidate();
                naglowekPanel.repaint();

            } else if (lastPanelTarget == PanelTarget.POZYCJE) {
                pozycjePanel.removeAll();
                paramPozycjeCombos.clear();

                int rowPozycje = 0;
                for (String p : params) {
                    if (positionWhitelist.contains(p)) {
                        JLabel lbl = new JLabel(p);
                        JComboBox<String> combo = new JComboBox<>();
                        combo.addItem("BRAK");
                        pozycjePanel.add(lbl, grid(0, rowPozycje));
                        pozycjePanel.add(combo, grid(1, rowPozycje));
                        paramPozycjeCombos.put(p, combo);
                        rowPozycje++;
                    }
                }
                if (rowPozycje == 0) {
                    for (String p : params) {
                        JLabel lbl = new JLabel(p);
                        JComboBox<String> combo = new JComboBox<>();
                        combo.addItem("BRAK");
                        pozycjePanel.add(lbl, grid(0, rowPozycje));
                        pozycjePanel.add(combo, grid(1, rowPozycje));
                        paramPozycjeCombos.put(p, combo);
                        rowPozycje++;
                    }
                }

                updateParamCombos();
                pozycjePanel.revalidate();
                pozycjePanel.repaint();
            }

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd parametrów funkcji: " + ex.getMessage());
        }
    }

    private GridBagConstraints grid(int x, int y) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = x;
        gbc.gridy = y;
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        return gbc;
    }

    private void moveSelected(JList<String> from, JList<String> to) {
        DefaultListModel<String> modelTo = (DefaultListModel<String>) to.getModel();
        DefaultListModel<String> modelFrom = (DefaultListModel<String>) from.getModel();
        for (String selected : from.getSelectedValuesList()) {
            if (!modelTo.contains(selected)) {
                modelTo.addElement(selected);
                modelFrom.removeElement(selected);
            }
        }
        updateParamCombos();
        refreshLinkingCombos();
    }

    private void copyProfile() {
        String source = (String) comboProfiles.getSelectedItem();
        if (source == null || source.isBlank()) {
            JOptionPane.showMessageDialog(this, "Wybierz najpierw profil do skopiowania z listy.");
            return;
        }

        String target = JOptionPane.showInputDialog(this, "Podaj nazwę nowego profilu:", source + "_kopia");
        if (target == null) {
            return; // anulowano
        }

        target = target.trim();
        if (target.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Nazwa nowego profilu nie może być pusta.");
            return;
        }
        if (target.equalsIgnoreCase(source)) {
            JOptionPane.showMessageDialog(this, "Nazwa nowego profilu musi być inna niż źródłowego.");
            return;
        }

        // FINALNA kopia do użycia w lambdzie
        final String targetName = target;

        List<String> existing = JsonProfileManager.listProfiles();
        if (existing.stream().anyMatch(p -> p != null && p.equalsIgnoreCase(targetName))) {
            JOptionPane.showMessageDialog(this, "Profil o nazwie '" + targetName + "' już istnieje.");
            return;
        }

        try {
            JsonProfileManager.copyProfile(source, targetName);
            JOptionPane.showMessageDialog(this, "Skopiowano profil '" + source + "' → '" + targetName + "'.");
            loadProfiles();
            comboProfiles.setSelectedItem(targetName);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd kopiowania profilu: " + ex.getMessage());
            ex.printStackTrace();
        }
    }

    private void updateParamCombos() {
        if (listRequiredDocs == null || listRequiredPos == null) {
            return;
        }

        List<String> docs = getListData(listRequiredDocs);
        List<String> pos = getListData(listRequiredPos);

        for (JComboBox<String> combo : paramNaglowekCombos.values()) {
            Object selected = combo.getSelectedItem();
            combo.removeAllItems();
            combo.addItem("BRAK");
            for (String col : docs) {
                combo.addItem(col);
            }
            if (selected != null) {
                combo.setSelectedItem(selected);
            }
        }

        for (JComboBox<String> combo : paramPozycjeCombos.values()) {
            Object selected = combo.getSelectedItem();
            combo.removeAllItems();
            combo.addItem("BRAK");
            for (String col : pos) {
                combo.addItem(col);
            }
            if (selected != null) {
                combo.setSelectedItem(selected);
            }
        }
    }

    private List<String> getListData(JList<String> list) {
        List<String> data = new ArrayList<>();
        if (list == null || list.getModel() == null) {
            return data;
        }
        for (int i = 0; i < list.getModel().getSize(); i++) {
            data.add(list.getModel().getElementAt(i));
        }
        return data;
    }

    private List<String> getAllCurrentColumns(JList<String> listAll, JList<String> listRequired) {
        Set<String> set = new TreeSet<>();
        if (listAll != null && listAll.getModel() != null) {
            for (int i = 0; i < listAll.getModel().getSize(); i++) {
                set.add(listAll.getModel().getElementAt(i));
            }
        }
        if (listRequired != null && listRequired.getModel() != null) {
            for (int i = 0; i < listRequired.getModel().getSize(); i++) {
                set.add(listRequired.getModel().getElementAt(i));
            }
        }
        return new ArrayList<>(set);
    }

    private void updateListModel(JList<String> list, List<String> data) {
        DefaultListModel<String> model = (DefaultListModel<String>) list.getModel();
        model.clear();
        for (String s : data) {
            model.addElement(s);
        }
    }

    private void refreshLinkingCombos() {
        // Kolumny wiążące (nagłówki)
        if (comboLinkColDocs != null && listAllDocs != null && listRequiredDocs != null) {
            List<String> docsCols = getAllCurrentColumns(listAllDocs, listRequiredDocs);
            Object selDocs = comboLinkColDocs.getSelectedItem();
            comboLinkColDocs.removeAllItems();
            for (String c : docsCols) {
                comboLinkColDocs.addItem(c);
            }
            if (selDocs == null && docsCols.stream().anyMatch(s -> "ID_DOK".equalsIgnoreCase(s))) {
                for (int i = 0; i < comboLinkColDocs.getItemCount(); i++) {
                    if ("ID_DOK".equalsIgnoreCase(comboLinkColDocs.getItemAt(i))) {
                        comboLinkColDocs.setSelectedIndex(i);
                        break;
                    }
                }
            } else if (selDocs != null) {
                comboLinkColDocs.setSelectedItem(selDocs);
            }
        }

        // Kolumny wiążące (pozycje)
        if (comboLinkColPos != null && listAllPos != null && listRequiredPos != null) {
            List<String> posCols = getAllCurrentColumns(listAllPos, listRequiredPos);
            Object selPos = comboLinkColPos.getSelectedItem();
            comboLinkColPos.removeAllItems();
            for (String c : posCols) {
                comboLinkColPos.addItem(c);
            }
            if (selPos == null && posCols.stream().anyMatch(s -> "ID_DOK".equalsIgnoreCase(s))) {
                for (int i = 0; i < comboLinkColPos.getItemCount(); i++) {
                    if ("ID_DOK".equalsIgnoreCase(comboLinkColPos.getItemAt(i))) {
                        comboLinkColPos.setSelectedIndex(i);
                        break;
                    }
                }
            } else if (selPos != null) {
                comboLinkColPos.setSelectedItem(selPos);
            }
        }
    }

    /*private void refreshFunctionCombos() {
    try {
        // Odczyt globalnych ustawień z settings.json
        String schema = com.magazyn.utils.SettingsManager.getLastSchema();
        String pkg    = com.magazyn.utils.SettingsManager.getLastPackage();
        boolean usePkg = com.magazyn.utils.SettingsManager.isUsePackage();

        // Domyślne wartości, jeśli jeszcze nie zapisano w dialogu
        if (schema == null || schema.isBlank()) schema = "BAZA_BPSC";
        if (pkg == null || pkg.isBlank())       pkg    = "RATIO_MRP05";

        java.util.List<String> subs;

        if (usePkg) {
            // Lista podprogramów tylko z wybranego pakietu w schemacie
            subs = com.magazyn.utils.OracleMetadataUtils.listSubprograms(schema, pkg);
        } else {
            // Lista wszystkich (standalone + pakietowe) w schemacie
            subs = com.magazyn.utils.OracleMetadataUtils.listSubprogramsInSchema(schema);
        }

        if (subs == null) subs = java.util.Collections.emptyList();

        // Zasil modele combów (Nagłówek/Pozycje)
        javax.swing.DefaultComboBoxModel<String> mNag = new javax.swing.DefaultComboBoxModel<>();
        javax.swing.DefaultComboBoxModel<String> mPoz = new javax.swing.DefaultComboBoxModel<>();
        mNag.addElement("BRAK");
        mPoz.addElement("BRAK");
        for (String s : subs) {
            mNag.addElement(s);
            mPoz.addElement(s);
        }

        if (comboFunctionsNaglowek != null) comboFunctionsNaglowek.setModel(mNag);
        if (comboFunctionsPozycje  != null) comboFunctionsPozycje.setModel(mPoz);

    } catch (Exception ex) {
               JOptionPane.showMessageDialog(this, "Błąd odświeżania funkcji: " + ex.getMessage());
        ex.printStackTrace();
    }
}*/
    private void refreshFunctionCombos() {
        try {
            // 1) Zapamiętaj bieżący wybór (przed zmianą modelu)
            String prevNag = (comboFunctionsNaglowek != null)
                    ? (String) comboFunctionsNaglowek.getSelectedItem()
                    : null;
            String prevPoz = (comboFunctionsPozycje != null)
                    ? (String) comboFunctionsPozycje.getSelectedItem()
                    : null;

            // 2) Odczyt globalnych ustawień z settings.json
            String schema = com.magazyn.utils.SettingsManager.getLastSchema();
            String pkg = com.magazyn.utils.SettingsManager.getLastPackage();
            boolean usePkg = com.magazyn.utils.SettingsManager.isUsePackage();

            if (schema == null || schema.isBlank()) {
                schema = "BAZA_BPSC";
            }
            if (pkg == null || pkg.isBlank()) {
                pkg = "RATIO_MRP05";
            }

            // 3) Pobierz listę subprogramów wg ustawień
            java.util.List<String> subs = usePkg
                    ? com.magazyn.utils.OracleMetadataUtils.listSubprograms(schema, pkg)
                    : com.magazyn.utils.OracleMetadataUtils.listSubprogramsInSchema(schema);

            if (subs == null) {
                subs = java.util.Collections.emptyList();
            }

            // 4) Zbuduj nowe modele z "BRAK" na początku
            javax.swing.DefaultComboBoxModel<String> mNag = new javax.swing.DefaultComboBoxModel<>();
            javax.swing.DefaultComboBoxModel<String> mPoz = new javax.swing.DefaultComboBoxModel<>();
            mNag.addElement("BRAK");
            mPoz.addElement("BRAK");
            for (String s : subs) {
                mNag.addElement(s);
                mPoz.addElement(s);
            }

            // 5) Podmień modele
            if (comboFunctionsNaglowek != null) {
                comboFunctionsNaglowek.setModel(mNag);
            }
            if (comboFunctionsPozycje != null) {
                comboFunctionsPozycje.setModel(mPoz);
            }

            // 6) Przywróć poprzedni wybór (jeśli nadal istnieje), inaczej zostaw "BRAK"
            restoreSelectionIfPresent(comboFunctionsNaglowek, prevNag);
            restoreSelectionIfPresent(comboFunctionsPozycje, prevPoz);

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd odświeżania funkcji: " + ex.getMessage());
            ex.printStackTrace();
        }
    }

    /**
     * Pomocnik: jeśli 'value' istnieje w modelu comboboxa, ustaw je; inaczej
     * nic nie rób (pozostanie "BRAK").
     */
    private void restoreSelectionIfPresent(javax.swing.JComboBox<String> combo, String value) {
        if (combo == null || value == null || value.isBlank()) {
            return;
        }
        javax.swing.ComboBoxModel<String> model = combo.getModel();
        for (int i = 0; i < model.getSize(); i++) {
            String it = model.getElementAt(i);
            if (it != null && it.equalsIgnoreCase(value)) {
                combo.setSelectedIndex(i);
                return;
            }
        }
        // Jeśli nie znaleziono, pozostaw bieżącą selekcję (domyślnie "BRAK")
    }

private void saveProfile() {
    String profileName = txtProfileName.getText().trim();
    if (profileName.isEmpty()) {
        JOptionPane.showMessageDialog(this, "Podaj nazwę profilu");
        return;
    }

    List<String> docs = getListData(listRequiredDocs);
    List<String> pos  = getListData(listRequiredPos);

    Map<String, String> paramNaglowek = new LinkedHashMap<>();
    for (String param : paramNaglowekCombos.keySet()) {
        paramNaglowek.put(param, (String) paramNaglowekCombos.get(param).getSelectedItem());
    }

    Map<String, String> paramPozycje = new LinkedHashMap<>();
    for (String param : paramPozycjeCombos.keySet()) {
        paramPozycje.put(param, (String) paramPozycjeCombos.get(param).getSelectedItem());
    }

    String funNag = comboFunctionsNaglowek != null ? (String) comboFunctionsNaglowek.getSelectedItem() : null;
    String funPoz = comboFunctionsPozycje  != null ? (String) comboFunctionsPozycje.getSelectedItem()  : null;
    if (funNag != null && !"BRAK".equals(funNag)) {
        paramNaglowek.put("__FUNCTION__", funNag);
    }
    if (funPoz != null && !"BRAK".equals(funPoz)) {
        paramPozycje.put("__FUNCTION__", funPoz);
    }

    // Kolumny wiążące
    String linkHdr = comboLinkColDocs != null ? (String) comboLinkColDocs.getSelectedItem() : null;
    String linkPos = comboLinkColPos  != null ? (String) comboLinkColPos.getSelectedItem()  : null;

    // Nazwy tabel z combów
    String tableHdr = comboHeaderTable    != null ? (String) comboHeaderTable.getSelectedItem()    : headerTableName;
    String tablePos = comboPositionsTable != null ? (String) comboPositionsTable.getSelectedItem() : positionsTableName;

    // NOWE: parametr linkujący (pozycje) -> ID nagłówka
    String idParam = comboIdDokParamPozycje != null ? (String) comboIdDokParamPozycje.getSelectedItem() : null;
    if (idParam != null && !idParam.isBlank()) {
        // tymczasowo do mapy — JsonProfileManager przeniesie do top-level ("paramIdDokPozycje")
        paramPozycje.put("__PARAM_ID_DOK__", idParam);
    }

    // Fallback: zapisz do map (JsonProfileManager może przenieść do top-level)
    if (tableHdr != null && !tableHdr.isBlank()) {
        paramNaglowek.put("__TABLE_HDR__", tableHdr.trim().toUpperCase(Locale.ROOT));
    }
    if (tablePos != null && !tablePos.isBlank() && !"BRAK".equalsIgnoreCase(tablePos)) {
        paramPozycje.put("__TABLE_POS__", tablePos.trim().toUpperCase(Locale.ROOT));
    }
    if (linkHdr != null && !linkHdr.isBlank()) {
        paramNaglowek.put("__LINK_HDR__", linkHdr);
    }
    if (linkPos != null && !linkPos.isBlank()) {
        paramPozycje.put("__LINK_POS__", linkPos);
    }

    // === NOWE: dopięcie schema/package/usePackage z settings.json (top-level przez JsonProfileManager) ===
    String schema  = com.magazyn.utils.SettingsManager.getLastSchema();
    String pkg     = com.magazyn.utils.SettingsManager.getLastPackage();
    boolean usePkg = com.magazyn.utils.SettingsManager.isUsePackage();

    if (schema == null || schema.isBlank()) {
        JOptionPane.showMessageDialog(this, "Brak schematu w ustawieniach. Ustaw Schema w oknie 'Schema/Pakiet…'.");
        return;
    }

    // dopinamy "magiczne" klucze — manager zapisze je jako top-level
    paramNaglowek.put("__SCHEMA__", schema.trim().toUpperCase(Locale.ROOT));
    if (pkg != null && !pkg.isBlank()) {
        paramNaglowek.put("__PACKAGE__", pkg.trim().toUpperCase(Locale.ROOT));
    }
    paramNaglowek.put("__USE_PACKAGE__", String.valueOf(usePkg));

    try {
        JsonProfileManager.saveProfile(profileName, docs, pos, paramNaglowek, paramPozycje);
        JOptionPane.showMessageDialog(this, "Profil zapisany!");
        loadProfiles();
    } catch (Exception ex) {
        JOptionPane.showMessageDialog(this, "Błąd zapisu: " + ex.getMessage());
        ex.printStackTrace();
    }
}
   /* private void saveProfile() {
        String profileName = txtProfileName.getText().trim();
        if (profileName.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Podaj nazwę profilu");
            return;
        }

        List<String> docs = getListData(listRequiredDocs);
        List<String> pos = getListData(listRequiredPos);

        Map<String, String> paramNaglowek = new LinkedHashMap<>();
        for (String param : paramNaglowekCombos.keySet()) {
            paramNaglowek.put(param, (String) paramNaglowekCombos.get(param).getSelectedItem());
        }

        Map<String, String> paramPozycje = new LinkedHashMap<>();
        for (String param : paramPozycjeCombos.keySet()) {
            paramPozycje.put(param, (String) paramPozycjeCombos.get(param).getSelectedItem());
        }

        String funNag = comboFunctionsNaglowek != null ? (String) comboFunctionsNaglowek.getSelectedItem() : null;
        String funPoz = comboFunctionsPozycje != null ? (String) comboFunctionsPozycje.getSelectedItem() : null;
        if (funNag != null && !"BRAK".equals(funNag)) {
            paramNaglowek.put("__FUNCTION__", funNag);
        }
        if (funPoz != null && !"BRAK".equals(funPoz)) {
            paramPozycje.put("__FUNCTION__", funPoz);
        }

        // Kolumny wiążące
        String linkHdr = comboLinkColDocs != null ? (String) comboLinkColDocs.getSelectedItem() : null;
        String linkPos = comboLinkColPos != null ? (String) comboLinkColPos.getSelectedItem() : null;

        // Nazwy tabel z combów
        String tableHdr = comboHeaderTable != null ? (String) comboHeaderTable.getSelectedItem() : headerTableName;
        String tablePos = comboPositionsTable != null ? (String) comboPositionsTable.getSelectedItem() : positionsTableName;

        // NOWE: parametr linkujący (pozycje) -> ID nagłówka
        String idParam = comboIdDokParamPozycje != null ? (String) comboIdDokParamPozycje.getSelectedItem() : null;
        if (idParam != null && !idParam.isBlank()) {
            // tymczasowo do mapy — JsonProfileManager przeniesie do top-level ("paramIdDokPozycje")
            paramPozycje.put("__PARAM_ID_DOK__", idParam);
        }

        // Fallback: zapisz do map (JsonProfileManager może przenieść do top-level)
        if (tableHdr != null && !tableHdr.isBlank()) {
            paramNaglowek.put("__TABLE_HDR__", tableHdr.trim().toUpperCase(Locale.ROOT));
        }
        if (tablePos != null && !tablePos.isBlank() && !"BRAK".equalsIgnoreCase(tablePos)) {
            paramPozycje.put("__TABLE_POS__", tablePos.trim().toUpperCase(Locale.ROOT));
        }
        if (linkHdr != null && !linkHdr.isBlank()) {
            paramNaglowek.put("__LINK_HDR__", linkHdr);
        }
        if (linkPos != null && !linkPos.isBlank()) {
            paramPozycje.put("__LINK_POS__", linkPos);
        }

        try {
            JsonProfileManager.saveProfile(profileName, docs, pos, paramNaglowek, paramPozycje);
            JOptionPane.showMessageDialog(this, "Profil zapisany!");
            loadProfiles();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd zapisu: " + ex.getMessage());
        }
    }
*/
    @SuppressWarnings("unchecked")
    /*   private void loadProfile() {
        String profileName = (String) comboProfiles.getSelectedItem();
        if (profileName == null) {
            JOptionPane.showMessageDialog(this, "Wybierz profil z listy");
            return;
        }

        try {
            Map<String, Object> profile = JsonProfileManager.loadProfile(profileName);
            if (profile != null) {
                // (A) Tabele z profilu (top-level) lub fallback z map
                Map<String, String> savedHeaderMap = JsonProfileManager.getHeaderParamMap(profile);
                Map<String, String> savedPositionsMap = JsonProfileManager.getPositionsParamMap(profile);

                Object tNag = profile.get("tabelaNaglowek");
                Object tPoz = profile.get("tabelaPozycje");

                String tableHdr = (tNag instanceof String && !((String) tNag).isBlank())
                        ? ((String) tNag).trim().toUpperCase(Locale.ROOT)
                        : savedHeaderMap.get("__TABLE_HDR__");
                String tablePos = (tPoz instanceof String && !((String) tPoz).isBlank())
                        ? ((String) tPoz).trim().toUpperCase(Locale.ROOT)
                        : savedPositionsMap.get("__TABLE_POS__");

                headerTableName = (tableHdr != null && !tableHdr.isBlank()) ? tableHdr : "DOKUMENTY";
                positionsTableName = (tablePos != null && !tablePos.isBlank()) ? tablePos : "POZYCJE_DOKUMENTOW";

                // (B) Zasil listy „wymaganych” i „dostępnych” kolumn z profilu
                updateListModel(listRequiredDocs, (List<String>) profile.get("dokumenty"));
                updateListModel(listRequiredPos, (List<String>) profile.get("pozycje"));
                refreshAllLists();   // użyje headerTableName/positionsTableName
                updateParamCombos();
                refreshLinkingCombos();

                // (C) Funkcje
                String funNag = JsonProfileManager.getHeaderFunction(profile);
                String funPoz = JsonProfileManager.getPositionsFunction(profile);

                if (comboFunctionsNaglowek != null && funNag != null) {
                    comboFunctionsNaglowek.setSelectedItem(funNag);
                    for (java.awt.event.ActionListener al : comboFunctionsNaglowek.getActionListeners()) {
                        al.actionPerformed(new java.awt.event.ActionEvent(comboFunctionsNaglowek,
                                java.awt.event.ActionEvent.ACTION_PERFORMED, "loadProfileSelectNaglowek"));
                    }
                }
                if (comboFunctionsPozycje != null && funPoz != null) {
                    comboFunctionsPozycje.setSelectedItem(funPoz);
                    for (java.awt.event.ActionListener al : comboFunctionsPozycje.getActionListeners()) {
                        al.actionPerformed(new java.awt.event.ActionEvent(comboFunctionsPozycje,
                                java.awt.event.ActionEvent.ACTION_PERFORMED, "loadProfileSelectPozycje"));
                    }
                }

                // (D) Automatyczne przypisanie mapowań parametrów (case-insensitive)
                if (funNag != null && !"BRAK".equals(funNag)) {
                    List<String> currentHeaderParams = OracleMetadataUtils.listFunctionParams(funNag);
                    Map<String, String> headerAutoMap = OracleMetadataUtils.mapParamsCaseInsensitive(savedHeaderMap, currentHeaderParams);
                    for (Map.Entry<String, String> e : headerAutoMap.entrySet()) {
                        JComboBox<String> cb = this.paramNaglowekCombos.get(e.getKey());
                        if (cb != null) {
                            cb.setSelectedItem(e.getValue());
                        }
                    }
                } else {
                    for (Map.Entry<String, String> e : savedHeaderMap.entrySet()) {
                        JComboBox<String> cb = this.paramNaglowekCombos.get(e.getKey());
                        if (cb != null) {
                            cb.setSelectedItem(e.getValue());
                        }
                    }
                }

                if (funPoz != null && !"BRAK".equals(funPoz)) {
                    List<String> currentPositionParams = OracleMetadataUtils.listFunctionParams(funPoz);
                    Map<String, String> positionsAutoMap = OracleMetadataUtils.mapParamsCaseInsensitive(savedPositionsMap, currentPositionParams);
                    for (Map.Entry<String, String> e : positionsAutoMap.entrySet()) {
                        JComboBox<String> cb = this.paramPozycjeCombos.get(e.getKey());
                        if (cb != null) {
                            cb.setSelectedItem(e.getValue());
                        }
                    }
                } else {
                    for (Map.Entry<String, String> e : savedPositionsMap.entrySet()) {
                        JComboBox<String> cb = this.paramPozycjeCombos.get(e.getKey());
                        if (cb != null) {
                            cb.setSelectedItem(e.getValue());
                        }
                    }
                }

                // (E) Kolumny wiążące z profilu (top-level) lub fallback z map
                Object linkHdrObj = profile.get("kolumnaWiazacaNaglowek");
                Object linkPosObj = profile.get("kolumnaWiazacaPozycje");

                String linkHdr = (linkHdrObj instanceof String) ? (String) linkHdrObj : savedHeaderMap.get("__LINK_HDR__");
                String linkPos = (linkPosObj instanceof String) ? (String) linkPosObj : savedPositionsMap.get("__LINK_POS__");

                if (comboLinkColDocs != null && linkHdr != null) {
                    comboLinkColDocs.setSelectedItem(linkHdr);
                }
                if (comboLinkColPos != null && linkPos != null) {
                    comboLinkColPos.setSelectedItem(linkPos);
                }

                // (F) Ustaw comboboksy tabel na wczytane wartości
                if (comboHeaderTable != null) {
                    comboHeaderTable.setSelectedItem(headerTableName);
                }
                if (comboPositionsTable != null) {
                    comboPositionsTable.setSelectedItem(
                            positionsTableName != null ? positionsTableName : "BRAK"
                    );
                }

                // (G) Wczytaj „parametr linkujący (pozycje) → ID nagłówka”
                String idParamSaved = JsonProfileManager.getPositionsIdDokParam(profile); // wymaga gettera w JsonProfileManager
                if (comboIdDokParamPozycje != null && idParamSaved != null) {
                    comboIdDokParamPozycje.setSelectedItem(idParamSaved);
                }
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd wczytania: " + ex.getMessage());
        }
    }*/

    private void loadProfile() {
        String profileName = (String) comboProfiles.getSelectedItem();
        if (profileName == null) {
            JOptionPane.showMessageDialog(this, "Wybierz profil z listy");
            return;
        }

        try {
            Map<String, Object> profile = JsonProfileManager.loadProfile(profileName);
            if (profile != null) {
                // (A) Tabele z profilu (top-level) lub fallback z map
                Map<String, String> savedHeaderMap = JsonProfileManager.getHeaderParamMap(profile);
                Map<String, String> savedPositionsMap = JsonProfileManager.getPositionsParamMap(profile);

                Object tNag = profile.get("tabelaNaglowek");
                Object tPoz = profile.get("tabelaPozycje");

                String tableHdr = (tNag instanceof String && !((String) tNag).isBlank())
                        ? ((String) tNag).trim().toUpperCase(Locale.ROOT)
                        : savedHeaderMap.get("__TABLE_HDR__");
                String tablePos = (tPoz instanceof String && !((String) tPoz).isBlank())
                        ? ((String) tPoz).trim().toUpperCase(Locale.ROOT)
                        : savedPositionsMap.get("__TABLE_POS__");

                headerTableName = (tableHdr != null && !tableHdr.isBlank()) ? tableHdr : "DOKUMENTY";
                positionsTableName = (tablePos != null && !tablePos.isBlank()) ? tablePos : "POZYCJE_DOKUMENTOW";

                // (B) Zasil listy „wymaganych” i „dostępnych” kolumn z profilu
                updateListModel(listRequiredDocs, (List<String>) profile.get("dokumenty"));
                updateListModel(listRequiredPos, (List<String>) profile.get("pozycje"));
                refreshAllLists();   // użyje headerTableName/positionsTableName
                updateParamCombos();
                refreshLinkingCombos();

                // (C) Funkcje
                String funNag = JsonProfileManager.getHeaderFunction(profile);
                String funPoz = JsonProfileManager.getPositionsFunction(profile);

                if (comboFunctionsNaglowek != null && funNag != null) {
                    comboFunctionsNaglowek.setSelectedItem(funNag);
                    for (java.awt.event.ActionListener al : comboFunctionsNaglowek.getActionListeners()) {
                        al.actionPerformed(new java.awt.event.ActionEvent(comboFunctionsNaglowek,
                                java.awt.event.ActionEvent.ACTION_PERFORMED, "loadProfileSelectNaglowek"));
                    }
                }
                if (comboFunctionsPozycje != null && funPoz != null) {
                    comboFunctionsPozycje.setSelectedItem(funPoz);
                    for (java.awt.event.ActionListener al : comboFunctionsPozycje.getActionListeners()) {
                        al.actionPerformed(new java.awt.event.ActionEvent(comboFunctionsPozycje,
                                java.awt.event.ActionEvent.ACTION_PERFORMED, "loadProfileSelectPozycje"));
                    }
                }

                // (D) Automatyczne przypisanie mapowań parametrów (case-insensitive)
                if (funNag != null && !"BRAK".equals(funNag)) {
                    List<String> currentHeaderParams = OracleMetadataUtils.listFunctionParams(funNag);
                    Map<String, String> headerAutoMap = OracleMetadataUtils.mapParamsCaseInsensitive(savedHeaderMap, currentHeaderParams);
                    for (Map.Entry<String, String> e : headerAutoMap.entrySet()) {
                        JComboBox<String> cb = this.paramNaglowekCombos.get(e.getKey());
                        if (cb != null) {
                            cb.setSelectedItem(e.getValue());
                        }
                    }
                } else {
                    for (Map.Entry<String, String> e : savedHeaderMap.entrySet()) {
                        JComboBox<String> cb = this.paramNaglowekCombos.get(e.getKey());
                        if (cb != null) {
                            cb.setSelectedItem(e.getValue());
                        }
                    }
                }

                if (funPoz != null && !"BRAK".equals(funPoz)) {
                    List<String> currentPositionParams = OracleMetadataUtils.listFunctionParams(funPoz);
                    Map<String, String> positionsAutoMap = OracleMetadataUtils.mapParamsCaseInsensitive(savedPositionsMap, currentPositionParams);
                    for (Map.Entry<String, String> e : positionsAutoMap.entrySet()) {
                        JComboBox<String> cb = this.paramPozycjeCombos.get(e.getKey());
                        if (cb != null) {
                            cb.setSelectedItem(e.getValue());
                        }
                    }
                } else {
                    for (Map.Entry<String, String> e : savedPositionsMap.entrySet()) {
                        JComboBox<String> cb = this.paramPozycjeCombos.get(e.getKey());
                        if (cb != null) {
                            cb.setSelectedItem(e.getValue());
                        }
                    }
                }

                // (E) Kolumny wiążące z profilu (top-level) lub fallback z map
                Object linkHdrObj = profile.get("kolumnaWiazacaNaglowek");
                Object linkPosObj = profile.get("kolumnaWiazacaPozycje");

                String linkHdr = (linkHdrObj instanceof String) ? (String) linkHdrObj : savedHeaderMap.get("__LINK_HDR__");
                String linkPos = (linkPosObj instanceof String) ? (String) linkPosObj : savedPositionsMap.get("__LINK_POS__");

                if (comboLinkColDocs != null && linkHdr != null) {
                    comboLinkColDocs.setSelectedItem(linkHdr);
                }
                if (comboLinkColPos != null && linkPos != null) {
                    comboLinkColPos.setSelectedItem(linkPos);
                }

                // (F) Ustaw comboboksy tabel na wczytane wartości
                if (comboHeaderTable != null) {
                    comboHeaderTable.setSelectedItem(headerTableName);
                }
                if (comboPositionsTable != null) {
                    comboPositionsTable.setSelectedItem(
                            positionsTableName != null ? positionsTableName : "BRAK"
                    );
                }

                // (G) Wczytaj „parametr linkujący (pozycje) → ID nagłówka”
                String idParamSaved = JsonProfileManager.getPositionsIdDokParam(profile); // wymaga gettera w JsonProfileManager
                if (comboIdDokParamPozycje != null && idParamSaved != null) {
                    comboIdDokParamPozycje.setSelectedItem(idParamSaved);
                }
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd wczytania: " + ex.getMessage());
            ex.printStackTrace();
        }
    }

    private void deleteProfile() {
        String profileName = (String) comboProfiles.getSelectedItem();
        if (profileName == null) {
            JOptionPane.showMessageDialog(this, "Wybierz profil do usunięcia");
            return;
        }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Czy na pewno chcesz usunąć profil: " + profileName + "?",
                "Potwierdzenie", JOptionPane.YES_NO_OPTION);

        if (confirm == JOptionPane.YES_OPTION) {
            try {
                JsonProfileManager.deleteProfile(profileName);
                JOptionPane.showMessageDialog(this, "Profil usunięty!");
                loadProfiles();
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Błąd usuwania: " + ex.getMessage());
            }
        }
    }

// public method — wywołasz ją z MainForm po new ProfileConfigForm()
    public void selectAndLoadProfile(String profileName) {
        if (profileName == null || profileName.isBlank()) {
            return;
        }
        if (comboProfiles == null) {
            return;
        }
        comboProfiles.setSelectedItem(profileName);
        // wywołaj istniejący mechanizm wczytania profilu (Twoja metoda loadProfile())
        loadProfile();
    }

    private void loadProfiles() {
        comboProfiles.removeAllItems();
        for (String p : JsonProfileManager.listProfiles()) {
            comboProfiles.addItem(p);
        }
    }

    private void refreshAllLists() {
        try {
            // Dokumenty
            List<String> allDocs = OracleMetadataUtils.getTableColumns(
                    headerTableName == null ? "DOKUMENTY" : headerTableName
            );
            DefaultListModel<String> modelAllDocs = (DefaultListModel<String>) listAllDocs.getModel();
            modelAllDocs.clear();
            for (String col : allDocs) {
                if (!((DefaultListModel<String>) listRequiredDocs.getModel()).contains(col)) {
                    modelAllDocs.addElement(col);
                }
            }

            // Pozycje – jeżeli tabela jest wskazana
            DefaultListModel<String> modelAllPos = (DefaultListModel<String>) listAllPos.getModel();
            modelAllPos.clear();
            if (positionsTableName != null && !positionsTableName.isBlank()) {
                List<String> allPos = OracleMetadataUtils.getTableColumns(positionsTableName);
                for (String col : allPos) {
                    if (!((DefaultListModel<String>) listRequiredPos.getModel()).contains(col)) {
                        modelAllPos.addElement(col);
                    }
                }
            }

            refreshLinkingCombos();

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd ponownego wczytywania kolumn: " + ex.getMessage());
        }
    }

    // ===== Lokalny helper: lista tabel z Oracle (ALL_TABLES) =====
    private void loadTablesIntoCombo(JComboBox<String> combo) throws Exception {
        List<String> tables = new ArrayList<>();
        String sql = "SELECT TABLE_NAME FROM ALL_TABLES WHERE OWNER = ? ORDER BY TABLE_NAME";
        try (Connection conn = OracleConnectionManager.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, DEFAULT_OWNER.toUpperCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tables.add(rs.getString(1));
                }
            }
        }
        combo.removeAllItems();
        for (String t : tables) {
            combo.addItem(t);
        }
    }
}
