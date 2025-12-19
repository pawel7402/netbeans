package com.magazyn.gui;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.magazyn.utils.FileDrop;
import com.magazyn.csv.CsvParser;
import com.magazyn.csv.CsvUtils;
import com.magazyn.utils.JsonProfileManager;
import com.magazyn.utils.OracleConnectionManager;
import com.magazyn.utils.OracleMetadataUtils;
import com.magazyn.utils.SettingsManager;

import javax.swing.*;
import java.io.File;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.util.*;

public class MainForm extends javax.swing.JFrame {

    private Connection conn;
    private com.magazyn.table.DocumentTableModel tableModel;
    private com.magazyn.table.PositionTableModel positionModel;

    // Globalna mapa: klucz = DocId (LABELED) lub NumerDokumentu (UNLABELED)
    private Map<String, List<Map<String, String>>> allPositionsByDoc = new LinkedHashMap<>();
    private boolean useDocIdForFiltering = false; // ✅ Rozróżnienie trybu filtrowania

    private List<String> docHeaders;
    private List<String> posHeaders;
    private List<String> headers;

    private Map<String, Map<String, String>> currentMapping;
    private String linkColumnForDocuments = "NumerDokumentu"; // domyślnie
    private Set<String> importedPositionFiles = new HashSet<>();

// Tłumienie popupów podczas batcha (np. drag&drop wielu plików pozycji)
    private boolean suppressStatusPopup = false;

// (opcjonalnie) anty-dubel, gdyby dwa miejsca wywołały popup niemal jednocześnie
    private long lastStatusPopupTs = 0L;

// --- Pamięć ostatniego statusu (do dialogu po kliknięciu) ---
    private String lastStatusTitle = "";
    private String lastStatusProfile = "";
    private String lastStatusMappingInfo = "";
// (opcjonalnie) flaga do kontrolowanego bindowania kliknięcia na lblInfo
    private boolean statusClickBound = false;

// --- Tryb „Cichy”: nie aktualizuj statusu przy automatycznych operacjach (wczytania plików, batch) ---
    private boolean silentMode = false;

    public MainForm(Connection conn) {
        this.conn = conn;

        initComponents();

// tabela dokumentów
        tblDocuments.setFillsViewportHeight(true);
        tblDocuments.setOpaque(true);

// tabela pozycji
        tblPositions.setFillsViewportHeight(true);
        tblPositions.setOpaque(true);

        tblDocuments.setToolTipText("Przeciągnij i upuść plik CSV z nagłówkami tutaj");
        tblPositions.setToolTipText("Przeciągnij i upuść plik CSV z pozycjami tutaj");
        installDnDForTables();
        loadProfilesToCombo();
        initLogic();
    }

    public MainForm() {
        this(null);
    }

    private void initLogic() {
        tableModel = new com.magazyn.table.DocumentTableModel();
        tblDocuments.setModel(tableModel);

        positionModel = new com.magazyn.table.PositionTableModel();
        tblPositions.setModel(positionModel);

        lblInfo.setText("");
        lblInfo.setIconTextGap(8);

        // Obsługa przycisków
        btnLoadCSV.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                handleFile(fc.getSelectedFile().getAbsolutePath(), false);
            }
        });

        btnImport.addActionListener(e -> importSelected());
        btnShowPositions.addActionListener(e -> showPositions());

        btnImportPositions.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                handlePositionsFile(fc.getSelectedFile().getAbsolutePath());
            }
        });

        comboProfiles.addActionListener(e -> {
            String selected = (String) comboProfiles.getSelectedItem();
            if (selected != null && !selected.trim().isEmpty()) {
                SettingsManager.setLastProfile(selected);
            }
        });

// ==== Tryb cichy: checkbox w pasku narzędziowym ====
        if (chkSilentMode == null) {
            chkSilentMode = new javax.swing.JCheckBox("Tryb cichy");
            chkSilentMode.setToolTipText("Nie aktualizuj statusu podczas automatycznych operacji (wczytanie plików, batch)");
            chkSilentMode.setSelected(SettingsManager.isAutoApplyMappingOnStartup() == false ? true : SettingsManager.isSilentModeEnabled());
            // ↑ jeśli masz już w SettingsManager flagę silent, użyj jej. Jeśli nie, patrz punkt 2 poniżej.
            silentMode = SettingsManager.isSilentModeEnabled();
            chkSilentMode.setSelected(silentMode);
            System.out.println("INIT silentMode = " + silentMode);
            // Podłącz akcję
            chkSilentMode.addActionListener(e -> {
                silentMode = chkSilentMode.isSelected();
                SettingsManager.setSilentModeEnabled(silentMode); // patrz punkt 2
                System.out.println("CLICK silentMode = " + silentMode);
// Podbij pasek statusu informacyjnie:
                String profileName = (String) comboProfiles.getSelectedItem();
                showStatusBarAuto("Tryb " + (silentMode ? "cichy: WŁĄCZONY" : "cichy: WYŁĄCZONY"),
                        profileName, "statusy automatyczne " + (silentMode ? "wyciszone" : "aktywne"));
            });

            // Wstaw checkbox do Twojego górnego „paska przycisków”
            // (poniżej przykład: do GridLayout/GroupLayout możesz dodać w wierszu z przyciskami)
            // Jeśli używasz GroupLayout wygenerowanego przez NetBeans i masz sekcję z przyciskami, dodaj:
            // getContentPane().add(chkSilentMode);  // jeśli masz własny panel narzędzi u góry, dodaj do    // getContentPane().add(chkSilentMode);  // jeśli masz własny panel narzędzi u góry, dodaj do niego
        }
        // wczytaj aktualny stan z ustawień

        // Drag & Drop
        new FileDrop(panelDrop, files -> {
            if (files.length > 0) {
                handleFile(files[0].getAbsolutePath(), true);
            }
        });


        /*        new FileDrop(panelDropPositions, files -> {
            if (files.length > 0) {
                // Wczytaj pliki po cichu (bez dodatkowych popupów), ale zaktualizuj modele
                for (File file : files) {
                    System.out.println("Wczytuję plik pozycji: " + file.getAbsolutePath());
                    handlePositionsFile(file.getAbsolutePath()); // ta metoda już nie pokazuje popupów
                }

                // Po całym batchu — jeden zbiorczy status
                String selectedProfile = (String) comboProfiles.getSelectedItem();

                // Jeżeli chcesz zaktualizować mapping status w oparciu o bieżące nagłówki:
                String mappingInfo = "brak danych do nałożenia (wczytaj plik)";
                try {
                    if (selectedProfile != null && !selectedProfile.trim().isEmpty()
                            && docHeaders != null && !docHeaders.isEmpty()) {
                        Map<String, Map<String, String>> saved = loadMappingForProfile(selectedProfile);
                        if (saved != null && checkMappingHeaders(saved, docHeaders, posHeaders)) {
                            currentMapping = saved;
                            mappingInfo = "nałożono zapisane mapowanie";
                        } else {
                            currentMapping = autoMapByHeaders(selectedProfile, docHeaders, posHeaders);
                            mappingInfo = "nałożono automapowanie (dopasowane do nagłówków)";
                        }
                        summarizeMapping(currentMapping);
                    }
                } catch (Exception ex) {
                    mappingInfo = "błąd podczas nakładania mapowania: " + ex.getMessage();
                    ex.printStackTrace();
                }

                showStatusBar("Wczytano pliki pozycji (" + files.length + ")", selectedProfile, mappingInfo);
            }
        });
         */
// Obsługa przeciągania wielu plików pozycji (batch)
        new FileDrop(panelDropPositions, files -> {
            if (files.length > 0) {
                // Wczytaj wszystkie pliki pozycji — metoda handlePositionsFile nie wyświetla popupów
                for (File file : files) {
                    System.out.println("Wczytuję plik pozycji: " + file.getAbsolutePath());
                    handlePositionsFile(file.getAbsolutePath());
                }

                // Po całym batchu — jeden zbiorczy status (nakładanie mapowania TYLKO jeśli są nagłówki dokumentów)
                String selectedProfile = (String) comboProfiles.getSelectedItem();
                String mappingInfo = applyMappingOnlyWhenDocHeaders(selectedProfile);

                // Szanuje tryb cichy: w cichym nie        // Szanuje tryb cichy: w cichym nie pokaże statusu; w normalnym pokaże jeden zbiorczy
                showStatusBarAuto("Wczytano pliki pozycji (" + files.length + ")", selectedProfile, mappingInfo);
            }
        });
        // Listener na zaznaczenie dokumentu
        tblDocuments.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int row = tblDocuments.getSelectedRow();
                if (row >= 0) {
                    String key;
                    if (useDocIdForFiltering) {
                        key = String.valueOf(tableModel.getValueAt(row, tableModel.getColumnCount() - 1)); // ostatnia kolumna = DocId
                    } else {
                        key = getSelectedDocumentNumber();
                    }
                    updatePositionsTable(allPositionsByDoc.getOrDefault(key, new ArrayList<>()));
                }
            }
        });

// (opcjonalnie) skrót F5, gdy combo ma fokus:
        comboProfiles.getInputMap(javax.swing.JComponent.WHEN_FOCUSED)
                .put(javax.swing.KeyStroke.getKeyStroke("F5"), "reloadProfiles");
        comboProfiles.getActionMap().put("reloadProfiles", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                reloadProfilesActionPerformed(null);
            }
        });
// buton mapowanie start        

        btnMapping.addActionListener(e -> {

            String profileName = (String) comboProfiles.getSelectedItem();
            if (profileName == null) {
                JOptionPane.showMessageDialog(this, "Wybierz profil przed mapowaniem!");
                return;
            }

            // [GUARD ADD] --- sprawdzenia plików / nagłówków przed mapowaniem ---
            boolean hasDocs = (docHeaders != null && !docHeaders.isEmpty());
            boolean hasPos = (posHeaders != null && !posHeaders.isEmpty());

            if (!hasDocs && !hasPos) {
                JOptionPane.showMessageDialog(this, "Najpierw wczytaj plik(i).", "Informacja", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            if (!hasDocs && hasPos) {
                JOptionPane.showMessageDialog(this,
                        "Wczytano tylko pozycje — mapowanie nagłówków jest niemożliwe.\nWczytaj plik z nagłówkami.",
                        "Informacja", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            if (hasDocs && !hasPos) {
                // Tylko informacja – kontynuujemy, bo mapowanie nagłówków jest możliwe.
                JOptionPane.showMessageDialog(this,
                        "Wczytano tylko nagłówki — mapowanie pozycji będzie pominięte.\nJeśli chcesz mapować pozycje, wczytaj plik z pozycjami.",
                        "Informacja", JOptionPane.INFORMATION_MESSAGE);
            }
            // [END GUARD ADD]

            try {
                Map<String, Object> profile = JsonProfileManager.loadProfile(profileName);
                if (profile == null) {
                    JOptionPane.showMessageDialog(this, "Profil nie istnieje. Zapisz go w konfiguracji.");
                    return;
                }

                @SuppressWarnings("unchecked")
                List<String> profileDocs = (List<String>) profile.get("dokumenty");
                @SuppressWarnings("unchecked")
                List<String> profilePos = (List<String>) profile.get("pozycje");

                // Jeżeli nie masz pliku pozycji, przekaż pustą listę – jak w Twojej wersji
                List<String> posCols = (posHeaders != null) ? posHeaders : new ArrayList<>();

                // [GUARD ADD] — dodatkowy check „brak kolumn do mapowania”
                if (profileDocs == null || profileDocs.isEmpty()) {
                    JOptionPane.showMessageDialog(this, "Profil nie zawiera listy kolumn dokumentów do mapowania.", "Informacja", JOptionPane.INFORMATION_MESSAGE);
                    return;
                }
                if (docHeaders == null || docHeaders.isEmpty()) {
                    JOptionPane.showMessageDialog(this, "Brak kolumn dokumentów do mapowania. Wczytaj plik z nagłówkami.", "Informacja", JOptionPane.INFORMATION_MESSAGE);
                    return;
                }
                // [END GUARD ADD]

                // Utwórz okno mapowania z aktualnym kontekstem (profil + nagłówki plików)
                MappingForm mappingForm = new MappingForm(
                        this, profileName, profileDocs, profilePos, docHeaders, posCols
                );

                // >>> DEF. ZMIENNEJ 'saved' – wczytujemy mapowanie per profil z dysku
                Map<String, Map<String, String>> saved = loadMappingForProfile(profileName);

                // >>> Przygotuj mapę startową: jeśli zapisane mapowanie pasuje do nagłówków, używamy go;
                //     jeśli nie – automapujemy bazując na nagłówkach i profilowych listach kolumn
                Map<String, Map<String, String>> initial
                        = (saved != null && checkMappingHeaders(saved, docHeaders, posHeaders))
                        ? saved
                        : autoMapByHeaders(profileName, docHeaders, posHeaders);

                // >>> NAŁÓŻ mapowanie na GUI PRZED pokazaniem okna
                mappingForm.preloadMapping(initial);

                // Pokaż okno
                mappingForm.setVisible(true);

                // Po zamknięciu okna pobierz wynik mapowania
                /*           Map<String, Map<String, String>> mapping = mappingForm.getMapping();
        if (mapping != null) {
            currentMapping = mapping;

            // Zapisz mapowanie per profil (do ~/.magazyn_importer/mappings/<profil>_mapping.json)
            saveMappingForProfile(profileName, mapping);

            // Dodatkowo zapisz ścieżkę w SettingsManager (jeśli go używasz)
            SettingsManager.setLastMappingPath(getDefaultMappingFile(profileName).getAbsolutePath());

            System.out.println("Mapowanie dokumentów: " + mapping.get("dokumenty"));
            System.out.println("Mapowanie pozycji: " + mapping.get("pozycje"));

            JOptionPane.showMessageDialog(this, "Mapowanie zapisane i ustawione dla profilu: " + profileName);
        }*/
// Po zamknięciu okna pobierz wynik mapowania
                Map<String, Map<String, String>> mapping = mappingForm.getMapping();
                if (mapping != null) {

                    // [HEADERS-ONLY FIX MAIN] – defensywnie zapewnij pustą mapę "pozycje" (gdy mapowano tylko nagłówki)
                    if (!mapping.containsKey("pozycje") || mapping.get("pozycje") == null) {
                        mapping.put("pozycje", new java.util.LinkedHashMap<>());
                    }

                    currentMapping = mapping;

                    // [CONFIRM SAVE MAIN] – zapisz TYLKO gdy użytkownik potwierdził zapis w MappingForm (YES)
                    if (mappingForm.wasSaveConfirmed()) {
                        saveMappingForProfile(profileName, mapping);

                        // Zapis ścieżki w SettingsManager (jeśli go używasz)
                        SettingsManager.setLastMappingPath(getDefaultMappingFile(profileName).getAbsolutePath());

                        System.out.println("Mapowanie dokumentów: " + mapping.get("dokumenty"));
                        System.out.println("Mapowanie pozycji: " + mapping.get("pozycje"));

                        JOptionPane.showMessageDialog(this, "Mapowanie zapisane i ustawione dla profilu: " + profileName);
                    } else {
                        // NIE – ustawione tylko w pamięci, bez zapisu na dysk
                        System.out.println("Mapowanie ustawione (bez zapisu) dla profilu: " + profileName);
                        System.out.println("Mapowanie dokumentów: " + mapping.get("dokumenty"));
                        System.out.println("Mapowanie pozycji: " + mapping.get("pozycje"));

                        JOptionPane.showMessageDialog(this, "Mapowanie ustawione (bez zapisu).");
                    }
                }

            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Błąd otwierania okna mapowania: " + ex.getMessage());
                ex.printStackTrace();
            }

        });
        // buton mapowanie KONIEC

        btnReloadProfiles.addActionListener(evt -> reloadProfilesActionPerformed(evt));
        btnReloadProfiles.setToolTipText("Odśwież listę profili (F5)");
        btnReloadProfiles.setMnemonic('R'); // Alt+R
    }

// import na górze pliku (jeśli nie ma):
// import com.magazyn.utils.SettingsManager;
    private void reloadProfilesActionPerformed(java.awt.event.ActionEvent evt) {
        try {
            // 1) Zapamiętaj bieżący wybór (jeśli był)
            final String prevSelected = (String) comboProfiles.getSelectedItem();

            // 2) Odśwież listę profili w comboboxie
            loadProfilesToCombo();

            // 3) Przywróć wybór: poprzedni albo ostatni zapamiętany w SettingsManager
            String selectedProfile = prevSelected;
            if (selectedProfile == null || selectedProfile.trim().isEmpty()) {
                selectedProfile = SettingsManager.getLastProfile();
            }
            if (selectedProfile != null && !selectedProfile.trim().isEmpty()) {
                comboProfiles.setSelectedItem(selectedProfile);
                SettingsManager.setLastProfile(selectedProfile);
            }

            // 4) Nakładanie mapowania TYLKO jeśli mamy nagłówki dokumentów (docHeaders)
            //    Helper zwraca krótki opis: "nałożono zapisane mapowanie" / "nałożono automapowanie" / "brak danych..."
            String mappingInfo = applyMappingOnlyWhenDocHeaders(selectedProfile);

            // 5) RĘCZNY status — pokazujemy ZAWSZE (nie używaj showStatusBarAuto tutaj)
            showStatusBar("Reload", selectedProfile, mappingInfo);

        } catch (Exception ex) {
            // Bezpieczny fallback: pokaż błąd i zaloguj
            JOptionPane.showMessageDialog(this, "Błąd podczas odświeżania profili:\n" + ex.getMessage(),
                    "Błąd", JOptionPane.ERROR_MESSAGE);
            ex.printStackTrace();
        }
    }

    private String buildMappingDetails(Map<String, Map<String, String>> mapping) {
        if (mapping == null) {
            return "Brak aktywnego mapowania.\nNajpierw wczytaj plik i uruchom mapowanie.";
        }

        Map<String, String> docMap = mapping.getOrDefault("dokumenty", Collections.emptyMap());
        Map<String, String> posMap = mapping.getOrDefault("pozycje", Collections.emptyMap());

        // Policz ile zmapowanych (≠ "BRAK")
        long okDocs = docMap.values().stream().filter(v -> v != null && !"BRAK".equalsIgnoreCase(v)).count();
        long okPos = posMap.values().stream().filter(v -> v != null && !"BRAK".equalsIgnoreCase(v)).count();

        // Zbuduj listę braków (parametrów z "BRAK")
        List<String> missingDocs = new ArrayList<>();
        for (Map.Entry<String, String> e : docMap.entrySet()) {
            if (e.getValue() == null || "BRAK".equalsIgnoreCase(e.getValue())) {
                missingDocs.add(e.getKey());
            }
        }

        List<String> missingPos = new ArrayList<>();
        for (Map.Entry<String, String> e : posMap.entrySet()) {
            if (e.getValue() == null || "BRAK".equalsIgnoreCase(e.getValue())) {
                missingPos.add(e.getKey());
            }
        }

        String sDocs = missingDocs.isEmpty() ? "(brak braków)" : String.join(", ", missingDocs);
        String sPos = missingPos.isEmpty() ? "(brak braków)" : String.join(", ", missingPos);

        return "Podsumowanie mapowania:\n"
                + "Dokumenty: " + okDocs + "/" + docMap.size() + "\n"
                + "Pozycje:   " + okPos + "/" + posMap.size() + "\n\n"
                + "Brakujące parametry (dok): " + sDocs + "\n"
                + "Brakujące parametry (poz): " + sPos;
    }

    /**
     * Wyświetla JEDEN status w pasku (lblInfo): tytuł operacji, profil, liczba
     * wierszy i krótki status mapowania. Szczegóły mapowania trafiają w
     * tooltip, a kliknięcie w lblInfo otwiera szczegółowy dialog.
     */
    private void showStatusBar(String contextTitle, String profileName, String mappingInfo) {
        int rowsDocs = (tblDocuments.getModel() != null) ? tblDocuments.getRowCount() : 0;
        int rowsPos = (tblPositions.getModel() != null) ? tblPositions.getRowCount() : 0;

        final String profileInfo = (profileName == null || profileName.trim().isEmpty()) ? "<brak>" : profileName;
        lastStatusTitle = (contextTitle == null) ? "" : contextTitle;
        lastStatusProfile = profileInfo;
        lastStatusMappingInfo = (mappingInfo == null || mappingInfo.isBlank())
                ? "brak danych do nałożenia (wczytaj plik)"
                : mappingInfo;

        final String status = String.format("%s | Profil: %s | Dok: %d | Poz: %d | Mapowanie: %s",
                lastStatusTitle, lastStatusProfile, rowsDocs, rowsPos, lastStatusMappingInfo);

        javax.swing.SwingUtilities.invokeLater(() -> {
            lblInfo.setText(status);

            // Ikona wg trybu cichego
            javax.swing.ImageIcon icon = silentMode ? loadIcon("mute.png") : loadIcon("sound.png");
            lblInfo.setIcon(icon);

            // Kolor wg trybu cichego
            lblInfo.setForeground(silentMode ? new java.awt.Color(100, 100, 100) : java.awt.Color.BLACK);

            // Tooltip ze szczegółami mapowania (HTML)
            try {
                String details = buildMappingDetails(currentMapping);
                lblInfo.setToolTipText(
                        (details != null && !details.isBlank())
                        ? "<html>" + details.replace("\n", "<br/>") + "</html>"
                        : null
                );
            } catch (Exception ex) {
                lblInfo.setToolTipText(null);
                ex.printStackTrace();
            }

            attachStatusClickOnce(); // klik w lblInfo -> pełny dialog „Szczegóły mapowania”
        });

    }

    /**
     * Automatyczny status (wczytanie plików, batch) – respektuje tryb cichy.
     */
    private void showStatusBarAuto(String contextTitle, String profileName, String mappingInfo) {
        if (silentMode) {
            // nie aktualizuj statusu przy automatycznej operacji, jeśli tryb cichy włączony
            return;
        }
        showStatusBar(contextTitle, profileName, mappingInfo);
    }

    private void attachStatusClickOnce() {
        if (statusClickBound) {
            return;
        }

        lblInfo.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        lblInfo.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getButton() == java.awt.event.MouseEvent.BUTTON1) {
                    showStatusDetailsDialog();
                }
            }
        });
        statusClickBound = true;
    }

    /**
     * Dialog szczegółowy: tytuł, nazwa profilu, liczby wierszy, status
     * mapowania + szczegóły (z mapowania).
     */
    private void showStatusDetailsDialog() {
        int rowsDocs = (tblDocuments.getModel() != null) ? tblDocuments.getRowCount() : 0;
        int rowsPos = (tblPositions.getModel() != null) ? tblPositions.getRowCount() : 0;

        String details = buildMappingDetails(currentMapping); // Twoja metoda z listą „BRAK” i licznikami zmapowanych

        String body
                = "Załadowano profil: " + lastStatusProfile + "\n"
                + "Dokumenty w tabeli: " + rowsDocs + "\n"
                + "Pozycje w tabeli: " + rowsPos + "\n"
                + "Mapowanie: " + lastStatusMappingInfo + "\n\n"
                + details;

        Object[] options = {"OK", "Kopiuj do schowka"};
        int choice = JOptionPane.showOptionDialog(
                this,
                body,
                lastStatusTitle == null || lastStatusTitle.isBlank() ? "Status" : lastStatusTitle,
                JOptionPane.YES_NO_OPTION,
                JOptionPane.INFORMATION_MESSAGE,
                null,
                options,
                options[0]
        );

        if (choice == 1) {
            try {
                java.awt.datatransfer.StringSelection sel
                        = new java.awt.datatransfer.StringSelection(body);
                java.awt.Toolkit.getDefaultToolkit()
                        .getSystemClipboard()
                        .setContents(sel, null);
            } catch (Exception ignore) {
            }
        }
    }

    /**
     * Nakłada zapisane mapowanie lub automapę TYLKO jeśli mamy nagłówki
     * dokumentów (docHeaders). Zwraca krótki opis statusu do paska statusu.
     */
    private String applyMappingOnlyWhenDocHeaders(String profileName) {
        String mappingInfo = "brak danych do nałożenia (wczytaj plik dokumentów)";
        try {
            // Warunek: MUSZĄ być nagłówki dokumentów
            if (profileName != null && !profileName.trim().isEmpty()
                    && docHeaders != null && !docHeaders.isEmpty()) {

                Map<String, Map<String, String>> saved = loadMappingForProfile(profileName);

                if (saved != null && checkMappingHeaders(saved, docHeaders, posHeaders)) {
                    currentMapping = saved;
                    mappingInfo = "nałożono zapisane mapowanie";
                } else {
                    currentMapping = autoMapByHeaders(profileName, docHeaders, posHeaders);
                    mappingInfo = "nałożono automapowanie (dopasowane do nagłówków)";
                }
                summarizeMapping(currentMapping);
            }
        } catch (Exception ex) {
            mappingInfo = "błąd podczas nakładania mapowania: " + ex.getMessage();
            ex.printStackTrace();
        }
        return mappingInfo;
    }

    /**
     * Wyświetla JEDEN popup: nazwa profilu + liczba dokumentów/pozycji +
     * „Szczegóły mapowania”.
     *
     * @param title tytuł okna (np. „Reload”, „Plik dokumentów wczytany”, „Plik
     * pozycji wczytany”)
     * @param profileName nazwa załadowanego profilu (może być null/blank)
     * @param mappingInfo krótka informacja o mapowaniu
     * (zapisane/automapowane/brak)
     */
    private void showStatusPopup(String title, String profileName, String mappingInfo) {

// 1) Nie pokazuj popupu, jeśli włączone tłumienie (batch)
        if (suppressStatusPopup) {
            return;
        }

// 2) (opcjonalnie) anty-dubel w krótkim oknie czasowym
        long now = System.currentTimeMillis();
        if (now - lastStatusPopupTs < 250) {
            return;
        }
        lastStatusPopupTs = now;
//----
        int rowsDocs = (tblDocuments.getModel() != null) ? tblDocuments.getRowCount() : 0;
        int rowsPos = (tblPositions.getModel() != null) ? tblPositions.getRowCount() : 0;

        final String profileInfo = (profileName == null || profileName.trim().isEmpty()) ? "<brak>" : profileName;

        String mainMessage
                = "Załadowano profil: " + profileInfo + "\n"
                + "Dokumenty w tabeli: " + rowsDocs + "\n"
                + "Pozycje w tabeli: " + rowsPos + "\n"
                + "Mapowanie: " + mappingInfo;

        Object[] options = {"OK", "Szczegóły mapowania"};
        int choice = JOptionPane.showOptionDialog(
                this,
                mainMessage,
                title,
                JOptionPane.YES_NO_OPTION,
                JOptionPane.INFORMATION_MESSAGE,
                null,
                options,
                options[0]
        );

        if (choice == 1) {
            String details = buildMappingDetails(currentMapping);
            JOptionPane.showMessageDialog(
                    this,
                    details,
                    "Szczegóły mapowania",
                    JOptionPane.INFORMATION_MESSAGE
            );
        }
    }

    private void loadProfilesToCombo() {
        // zapamiętaj dotychczasowy wybór
        final String prevSelected = (String) comboProfiles.getSelectedItem();

        comboProfiles.removeAllItems();
        for (String p : JsonProfileManager.listProfiles()) {
            comboProfiles.addItem(p);
        }

        // przywróć poprzedni wybór (jeśli wciąż istnieje), inaczej użyj SettingsManager
        if (prevSelected != null) {
            comboProfiles.setSelectedItem(prevSelected);
        } else {
            String last = com.magazyn.utils.SettingsManager.getLastProfile();
            if (last != null) {
                comboProfiles.setSelectedItem(last);
            }
        }
    }

    private void handleFile(String path, boolean dropped) {
        importedPositionFiles.clear();
        try {
            String type = CsvUtils.detectFileType(path);

            // wyczyść aktualny stan tabel
            tableModel.clear();
            positionModel.clear();
            allPositionsByDoc.clear();

            switch (type) {
                case "LABELED": {
                    useDocIdForFiltering = true;

                    // Nagłówki z jednego pliku: dokumenty + pozycje
                    docHeaders = CsvParser.getHeadersForDocuments(path);
                    posHeaders = CsvParser.getHeadersForPositions(path);

                    // [GUARD ADD] — brak kolumn do mapowania
                    if (docHeaders == null || docHeaders.isEmpty()) {
                        JOptionPane.showMessageDialog(this, "Wczytany plik nie zawiera kolumn dokumentów do mapowania.", "Informacja", JOptionPane.INFORMATION_MESSAGE);
                    }

                    // Kolumny dla tabeli dokumentów (z kolumną "Import" i "DocId")
                    List<String> docCols = new ArrayList<>();
                    docCols.add("Import");
                    docCols.addAll(docHeaders);
                    docCols.add("DocId");
                    tableModel.setColumns(docCols);

                    // Kolumny dla tabeli pozycji (DocId + nagłówki pozycji)
                    List<String> posCols = new ArrayList<>();
                    posCols.add("DocId");
                    posCols.addAll(posHeaders);
                    positionModel.setColumns(posCols);

                    // Parsowanie danych (dokumenty + pozycje w mapie)
                    Map<String, Object> parsedData = CsvParser.parseLabeledWithDocsAndPositions(path);
                    @SuppressWarnings("unchecked")
                    List<Map<String, String>> docData = (List<Map<String, String>>) parsedData.get("documents");
                    @SuppressWarnings("unchecked")
                    Map<String, List<Map<String, String>>> posDataByDoc = (Map<String, List<Map<String, String>>>) parsedData.get("positions");
                    allPositionsByDoc = (posDataByDoc != null) ? posDataByDoc : new LinkedHashMap<>();

                    for (Map<String, String> docMap : docData) {
                        Object[] row = new Object[docCols.size()];
                        row[0] = true; // domyślnie importuj
                        for (int i = 1; i < docCols.size(); i++) {
                            row[i] = docMap.getOrDefault(docCols.get(i), "");
                        }
                        tableModel.addRow(row);
                    }

                    // Jeśli mamy dokumenty, pokaż od razu pozycje pierwszego
                    if (!docData.isEmpty()) {
                        String firstDocId = docData.get(0).get("DocId");
                        updatePositionsTable(allPositionsByDoc.getOrDefault(firstDocId, new ArrayList<>()));
                    }

                    // [GUARD ADD] — informacja, gdy brak pozycji
                    if (posHeaders == null || posHeaders.isEmpty()) {
                        JOptionPane.showMessageDialog(this, "Wczytany plik nie zawiera kolumn pozycji – mapowanie pozycji będzie pominięte.", "Informacja", JOptionPane.INFORMATION_MESSAGE);
                    }
                    break;
                }

                case "UNLABELED_HEADERS": {
                    // W pliku nagłówków dokumenty są bez DocId; używamy kolumny wiążącej (np. NumerDokumentu)
                    useDocIdForFiltering = false;

                    docHeaders = CsvParser.getHeaders(path);

                    // [GUARD ADD] — brak kolumn do mapowania
                    if (docHeaders == null || docHeaders.isEmpty()) {
                        JOptionPane.showMessageDialog(this, "Wczytany plik nie zawiera kolumn dokumentów do mapowania.", "Informacja", JOptionPane.INFORMATION_MESSAGE);
                        return;
                    }

                    // Ustal kolumnę wiążącą (ostatnio wybrana → jeśli istnieje w nagłówkach, inaczej wybór u użytkownika)
                    String lastColumn = loadLastLinkColumn();
                    if (lastColumn != null && docHeaders.contains(lastColumn)) {
                        linkColumnForDocuments = lastColumn;
                        System.out.println("Używam ostatnio wybranej kolumny wiążącej: " + linkColumnForDocuments);
                    } else if (!docHeaders.contains("NumerDokumentu")) {
                        linkColumnForDocuments = askUserForLinkColumn(docHeaders);
                    } else {
                        linkColumnForDocuments = "NumerDokumentu";
                    }

                    // Parsowanie dokumentów z pliku
                    List<Map<String, String>> docData = CsvParser.parseDynamic(path);

                    List<String> docCols = new ArrayList<>();
                    docCols.add("Import");
                    docCols.addAll(docHeaders);
                    tableModel.setColumns(docCols);

                    for (Map<String, String> docMap : docData) {
                        Object[] row = new Object[docCols.size()];
                        row[0] = true;
                        for (int i = 1; i < docCols.size(); i++) {
                            row[i] = docMap.getOrDefault(docCols.get(i), "");
                        }
                        tableModel.addRow(row);
                    }

                    // Pozycje dołączymy później z osobnego pliku (handlePositionsFile)
                    break;
                }

                case "POSITIONS_ONLY": {
                    // Jeśli to plik tylko z pozycjami → deleg                // Jeśli to plik tylko z pozycjami → deleguj i zakończ (mapowanie nakładamy wyłącznie po docHeaders)
                    handlePositionsFile(path);
                    // Zwracamy, bo reszta poniżej dotyczy dokumentów
                    return;
                }

                default: {
                    JOptionPane.showMessageDialog(this, "Nieznany format pliku.", "Błąd", JOptionPane.WARNING_MESSAGE);
                    return;
                }
            }

            // Informacja o liczbie dokumentów (lekki status natychmiastowy)
            lblInfo.setText("Wczytano dokumentów: " + tableModel.getRowCount());

            // Zapamiętaj ostatni plik (dla odtworzenia kontekstu)
            SettingsManager.setLastDataFiles(List.of(path));

            // === Nakładanie mapowania TYLKO gdy są nagłówki dokumentów ===
            String selectedProfile = (String) comboProfiles.getSelectedItem();
            String mappingInfo = applyMappingOnlyWhenDocHeaders(selectedProfile);

            // Jeden status (szanuje tryb cichy; jeśli włączony, nie wyświetli)
            showStatusBarAuto("Plik dokumentów wczytany", selectedProfile, mappingInfo);

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd przetwarzania:\n" + ex.getMessage(), "Błąd", JOptionPane.ERROR_MESSAGE);
            ex.printStackTrace();
        }
    }

    private void handlePositionsFile(String path) {
        String mappingInfo = "brak danych do nałożenia (wczytaj plik dokumentów)"; // <-- status mapowania do paska
        try {

            // ✅ Sprawdzenie czy plik był już wczytany
            if (importedPositionFiles.contains(path)) {
                System.out.println("Plik już był wczytany: " + path);
                JOptionPane.showMessageDialog(this, "Plik '" + path + "' został już zaimportowany.", "Informacja", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            importedPositionFiles.add(path);

            //List<String> posHeaders = CsvParser.getHeaders(path);
            posHeaders = CsvParser.getHeaders(path);
            List<Map<String, String>> posData = CsvParser.parseDynamic(path);

            positionModel.setColumns(posHeaders);

            for (Map<String, String> posMap : posData) {
                //String docNum = posMap.getOrDefault("NumerDokumentu", "").trim();
                //String docNum = posMap.getOrDefault(linkColumnForDocuments, "").trim();

                String docNum = "";
                for (Map.Entry<String, String> entry : posMap.entrySet()) {
                    if (entry.getKey().trim().equalsIgnoreCase(linkColumnForDocuments.trim())) {
                        docNum = entry.getValue().trim();
                        break;
                    }
                }

                allPositionsByDoc.computeIfAbsent(docNum, k -> new ArrayList<>()).add(posMap);
            }

            int selectedRow = tblDocuments.getSelectedRow();
            if (selectedRow >= 0) {
                String docNum = getSelectedDocumentNumber();
                updatePositionsTable(allPositionsByDoc.getOrDefault(docNum, new ArrayList<>()));
            }

            lblInfo.setText("Zaimportowano pozycje z pliku: " + path);

            // Dopisz plik do listy ostatnio używanych
            List<String> last = SettingsManager.getLastDataFiles();
            List<String> update = new ArrayList<>(last);
            update.add(path);
            SettingsManager.setLastDataFiles(update);

            // Jeżeli dokumenty są już wczytane – nałóż mapowanie lub automapuj
            String profileName = (String) comboProfiles.getSelectedItem();
            // --- ZAMIANA: centralnie przez helper; NIC nie nakładamy, gdy brak docHeaders ---
            mappingInfo = applyMappingOnlyWhenDocHeaders(profileName);

            // [GUARD ADD] — wyświetl info, jeśli brak nagłówków dokumentów
            if (docHeaders == null || docHeaders.isEmpty()) {
                JOptionPane.showMessageDialog(this,
                        "Wczytano tylko pozycje — mapowanie nagłówków jest niemożliwe.\nWczytaj plik z nagłówkami przed mapowaniem.",
                        "Informacja", JOptionPane.INFORMATION_MESSAGE);
            }

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd importu pozycji:\n" + ex.getMessage(),
                    "Błąd", JOptionPane.ERROR_MESSAGE);
            ex.printStackTrace();
        }

        String selectedProfile = (String) comboProfiles.getSelectedItem();

        // showStatusPopup("Plik pozycji wczytany", selectedProfile, "mapowanie ustawione (zapisane lub automapowane)");
        // --- ZAMIANA: status wg mappingInfo z helpera i tryb cichy (auto) ---
        showStatusBarAuto("Plik pozycji wczytany", selectedProfile, mappingInfo);

    }

    @SuppressWarnings("unchecked")
    private Map<String, Map<String, String>> autoMapByHeaders(String profileName,
            List<String> docHeaders,
            List<String> posHeaders) {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        Map<String, String> docMap = new LinkedHashMap<>();
        Map<String, String> posMap = new LinkedHashMap<>();

        try {
            Map<String, Object> profile = JsonProfileManager.loadProfile(profileName);
            List<String> profileDocs = (List<String>) profile.getOrDefault("dokumenty", List.of());
            List<String> profilePos = (List<String>) profile.getOrDefault("pozycje", List.of());

            Map<String, String> docH = new LinkedHashMap<>();
            if (docHeaders != null) {
                for (String h : docHeaders) {
                    docH.put(h.toUpperCase(Locale.ROOT), h);
                }
            }

            Map<String, String> posH = new LinkedHashMap<>();
            if (posHeaders != null) {
                for (String h : posHeaders) {
                    posH.put(h.toUpperCase(Locale.ROOT), h);
                }
            }

            // Dopasowanie 1:1 (case-insensitive) – jeśli brak, wpisujemy "BRAK"
            for (String pCol : profileDocs) {
                String key = pCol.toUpperCase(Locale.ROOT);
                docMap.put(pCol, docH.getOrDefault(key, "BRAK"));
            }
            for (String pCol : profilePos) {
                String key = pCol.toUpperCase(Locale.ROOT);
                posMap.put(pCol, posH.getOrDefault(key, "BRAK"));
            }
        } catch (Exception ex) {
            System.err.println("Auto-map error: " + ex.getMessage());
        }

        out.put("dokumenty", docMap);
        out.put("pozycje", posMap);
        return out;
    }

    private void summarizeMapping(Map<String, Map<String, String>> mapping) {
        if (mapping == null) {
            return;
        }
        Map<String, String> docMap = mapping.getOrDefault("dokumenty", Collections.emptyMap());
        Map<String, String> posMap = mapping.getOrDefault("pozycje", Collections.emptyMap());

        long okDocs = docMap.values().stream().filter(v -> v != null && !"BRAK".equalsIgnoreCase(v)).count();
        long okPos = posMap.values().stream().filter(v -> v != null && !"BRAK".equalsIgnoreCase(v)).count();

        System.out.println("Mapping summary: dokumenty OK=" + okDocs + "/" + docMap.size()
                + ", pozycje OK=" + okPos + "/" + posMap.size());
        // Jeżeli chcesz, pokaż krótkie okienko z brakującymi polami
        //  JOptionPane.showMessageDialog(this, "Zmapowane: dok=" + okDocs + "/" + docMap.size() + ", poz=" + okPos + "/" + posMap.size());
    }

    private File getDefaultMappingFile(String profileName) {
        String dir = System.getProperty("user.home")
                + File.separator + ".magazyn_importer"
                + File.separator + "mappings";
        return new File(dir, profileName + "_mapping.json");
    }

    private void saveMappingForProfile(String profileName, Map<String, Map<String, String>> mapping) {
        try {
            File f = getDefaultMappingFile(profileName);
            File dir = f.getParentFile();
            if (!dir.exists()) {
                dir.mkdirs();
            }
            new com.fasterxml.jackson.databind.ObjectMapper()
                    .writerWithDefaultPrettyPrinter()
                    .writeValue(f, mapping);
            System.out.println("Zapisano mapowanie: " + f.getAbsolutePath());
        } catch (Exception ex) {
            System.err.println("Błąd zapisu mapowania: " + ex.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Map<String, String>> loadMappingForProfile(String profileName) {
        try {
            File f = getDefaultMappingFile(profileName);
            if (!f.exists()) {
                return null;
            }
            return new com.fasterxml.jackson.databind.ObjectMapper().readValue(f, Map.class);
        } catch (Exception ex) {
            System.err.println("Błąd odczytu mapowania: " + ex.getMessage());
            return null;
        }
    }

    private boolean checkMappingHeaders(Map<String, Map<String, String>> mapping,
            List<String> docHeaders,
            List<String> posHeaders) {
        if (mapping == null) {
            return false;
        }

        Map<String, String> docMap = mapping.getOrDefault("dokumenty", Collections.emptyMap());
        Map<String, String> posMap = mapping.getOrDefault("pozycje", Collections.emptyMap());

        Set<String> docSet = new HashSet<>();
        if (docHeaders != null) {
            for (String h : docHeaders) {
                docSet.add(h.toUpperCase(Locale.ROOT));
            }
        }

        Set<String> posSet = new HashSet<>();
        if (posHeaders != null) {
            for (String h : posHeaders) {
                posSet.add(h.toUpperCase(Locale.ROOT));
            }
        }

        // wszystkie kolumny wskazane w mapowaniu muszą istnieć w aktualnych nagłówkach
        for (String fileCol : docMap.values()) {
            if (fileCol == null || "BRAK".equalsIgnoreCase(fileCol)) {
                continue;
            }
            if (!docSet.contains(fileCol.toUpperCase(Locale.ROOT))) {
                return false;
            }
        }
        for (String fileCol : posMap.values()) {
            if (fileCol == null || "BRAK".equalsIgnoreCase(fileCol)) {
                continue;
            }
            if (!posSet.contains(fileCol.toUpperCase(Locale.ROOT))) {
                return false;
            }
        }
        return true;
    }

    private String askUserForLinkColumn(List<String> headers) {
        Object selected = JOptionPane.showInputDialog(
                this,
                "Brak kolumny wiążącą. Wybierz kolumnę wiążącą dokumenty:",
                "Wybór kolumny",
                JOptionPane.QUESTION_MESSAGE,
                null,
                headers.toArray(),
                headers.get(0)
        );

        if (selected != null) {
            saveLastLinkColumn(selected.toString()); // ✅ zapisujemy wybór
            return selected.toString();
        }

        return selected != null ? selected.toString() : headers.get(0);

    }

    private void updatePositionsTable(List<Map<String, String>> positions) {
        List<Object[]> dynamicRows = new ArrayList<>();
        for (Map<String, String> posMap : positions) {
            Object[] row = new Object[positionModel.getColumnCount()];
            for (int i = 0; i < positionModel.getColumnCount(); i++) {
                String colName = positionModel.getColumnName(i);
                row[i] = posMap.getOrDefault(colName, "");
            }
            dynamicRows.add(row);
        }
        positionModel.setRows(dynamicRows);
    }

    private javax.swing.ImageIcon loadIcon(String name) {
        try {
            java.net.URL url = getClass().getResource("/icons/" + name);
            return (url != null) ? new javax.swing.ImageIcon(url) : null;
        } catch (Exception ex) {
            ex.printStackTrace();
            return null;
        }
    }

    private void importSelected() {
        int imported = 0;
        for (int i = 0; i < tableModel.getRowCount(); i++) {
            if (Boolean.TRUE.equals(tableModel.getValueAt(i, 0))) {
                imported++;
            }
        }
        lblInfo.setText("Zaimportowano: " + imported);
    }

    private void showPositions() {
        int row = tblDocuments.getSelectedRow();
        if (row == -1) {
            JOptionPane.showMessageDialog(this, "Wybierz dokument!");
            return;
        }

        String key = useDocIdForFiltering
                ? String.valueOf(tableModel.getValueAt(row, tableModel.getColumnCount() - 1))
                : getSelectedDocumentNumber();

        String msg = "Dokument: " + key
                + "\nLiczba pozycji: " + allPositionsByDoc.getOrDefault(key, new ArrayList<>()).size();

        JOptionPane.showMessageDialog(this, msg);
    }

    private void saveLastLinkColumn(String columnName) {
        try {
            File dir = new File(System.getProperty("user.home") + File.separator + ".magazyn_importer" + File.separator + "config");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            File file = new File(dir, "last_link_column.json");
            Map<String, String> data = new HashMap<>();
            data.put("lastLinkColumn", columnName);
            ObjectMapper mapper = new ObjectMapper();
            mapper.writeValue(file, data);
        } catch (Exception ex) {
            System.err.println("Nie udało się zapisać kolumny wiążącej: " + ex.getMessage());
        }
    }

    private String loadLastLinkColumn() {
        try {
            File file = new File(System.getProperty("user.home") + File.separator + ".magazyn_importer" + File.separator + "config" + File.separator + "last_link_column.json");
            if (!file.exists()) {
                return null;
            }
            ObjectMapper mapper = new ObjectMapper();
            Map<String, String> data = mapper.readValue(file, Map.class);
            return data.get("lastLinkColumn");
        } catch (Exception ex) {
            System.err.println("Nie udało się wczytać ostatniej kolumny wiążącej: " + ex.getMessage());
            return null;
        }
    }

    private void installDnDForTables() {
        // 1) Dokumenty
        // a) sam JTable
        new com.magazyn.utils.FileDrop(tblDocuments, files -> {
            for (java.io.File f : files) {
                handleFile(f.getAbsolutePath(), /*dropped=*/ true);
            }
        });
        // b) nagłówek tabeli (górny pasek z nazwami kolumn)
        new com.magazyn.utils.FileDrop(tblDocuments.getTableHeader(), files -> {
            for (java.io.File f : files) {
                handleFile(f.getAbsolutePath(), /*dropped=*/ true);
            }
        });
        // c) viewport przewijacza (jeśli tabela jest w JScrollPane)
        javax.swing.JScrollPane spDocs = (javax.swing.JScrollPane) javax.swing.SwingUtilities.getAncestorOfClass(javax.swing.JScrollPane.class, tblDocuments);
        if (spDocs != null && spDocs.getViewport() != null) {
            new com.magazyn.utils.FileDrop(spDocs.getViewport(), files -> {
                for (java.io.File f : files) {
                    handleFile(f.getAbsolutePath(), /*dropped=*/ true);
                }
            });
        }

        // 2) Pozycje
        new com.magazyn.utils.FileDrop(tblPositions, files -> {
            for (java.io.File f : files) {
                handlePositionsFile(f.getAbsolutePath());
            }
        });
        new com.magazyn.utils.FileDrop(tblPositions.getTableHeader(), files -> {
            for (java.io.File f : files) {
                handlePositionsFile(f.getAbsolutePath());
            }
        });
        javax.swing.JScrollPane spPos = (javax.swing.JScrollPane) javax.swing.SwingUtilities.getAncestorOfClass(javax.swing.JScrollPane.class, tblPositions);
        if (spPos != null && spPos.getViewport() != null) {
            new com.magazyn.utils.FileDrop(spPos.getViewport(), files -> {
                for (java.io.File f : files) {
                    handlePositionsFile(f.getAbsolutePath());
                }
            });
        }

        // kosmetyka: płynniejsze przewijanie przy drag
        tblDocuments.setAutoscrolls(true);
        tblPositions.setAutoscrolls(true);
    }

    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        jButton1 = new javax.swing.JButton();
        btnLoadCSV = new javax.swing.JButton();
        btnImport = new javax.swing.JButton();
        btnShowPositions = new javax.swing.JButton();
        jScrollPane1 = new javax.swing.JScrollPane();
        tblDocuments = new javax.swing.JTable();
        panelDrop = new javax.swing.JPanel();
        progressBar = new javax.swing.JProgressBar();
        lblInfo = new javax.swing.JLabel();
        lblPozycje = new javax.swing.JLabel();
        jScrollPane2 = new javax.swing.JScrollPane();
        tblPositions = new javax.swing.JTable();
        btnImportPositions = new javax.swing.JButton();
        panelDropPositions = new javax.swing.JPanel();
        btnConfigProfiles = new javax.swing.JButton();
        btnMapping = new javax.swing.JButton();
        comboProfiles = new javax.swing.JComboBox<>();
        jLabel1 = new javax.swing.JLabel();
        btnReloadProfiles = new javax.swing.JButton();
        chkSilentMode = new javax.swing.JCheckBox();

        jButton1.setText("jButton1");

        setDefaultCloseOperation(javax.swing.WindowConstants.EXIT_ON_CLOSE);
        setTitle("Import Dokumentów Magazynowych");
        addWindowListener(new java.awt.event.WindowAdapter() {
            public void windowOpened(java.awt.event.WindowEvent evt) {
                formWindowOpened(evt);
            }
        });

        btnLoadCSV.setText("Wczytaj CSV");
        btnLoadCSV.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnLoadCSVActionPerformed(evt);
            }
        });

        btnImport.setText("Importuj zaznaczone");
        btnImport.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnImportActionPerformed(evt);
            }
        });

        btnShowPositions.setText("Pokaż pozycje");

        tblDocuments.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {
                {null, null, null, null},
                {null, null, null, null},
                {null, null, null, null},
                {null, null, null, null}
            },
            new String [] {
                "Title 1", "Title 2", "Title 3", "Title 4"
            }
        ));
        tblDocuments.setAutoResizeMode(javax.swing.JTable.AUTO_RESIZE_OFF);
        jScrollPane1.setViewportView(tblDocuments);

        panelDrop.setBorder(javax.swing.BorderFactory.createTitledBorder(javax.swing.BorderFactory.createEtchedBorder(), "Przeciągnij plik CSV tutaj", javax.swing.border.TitledBorder.LEFT, javax.swing.border.TitledBorder.ABOVE_TOP));
        panelDrop.setToolTipText("Przeciągnij plik CSV tutaj");
        panelDrop.setLayout(new javax.swing.BoxLayout(panelDrop, javax.swing.BoxLayout.PAGE_AXIS));

        lblPozycje.setText("Pozycje :");

        tblPositions.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {
                {null, null, null, null},
                {null, null, null, null},
                {null, null, null, null},
                {null, null, null, null}
            },
            new String [] {
                "Title 1", "Title 2", "Title 3", "Title 4"
            }
        ));
        tblPositions.setAutoResizeMode(javax.swing.JTable.AUTO_RESIZE_OFF);
        jScrollPane2.setViewportView(tblPositions);

        btnImportPositions.setText("Importuj pozycje do zaznaczonego dokumentu");

        panelDropPositions.setBorder(javax.swing.BorderFactory.createTitledBorder(javax.swing.BorderFactory.createEtchedBorder(), "Przeciągnij plik CSV tutaj", javax.swing.border.TitledBorder.LEFT, javax.swing.border.TitledBorder.ABOVE_TOP));
        panelDropPositions.setToolTipText("Przeciągnij plik z pozycjami tutaj");
        panelDropPositions.setLayout(new javax.swing.BoxLayout(panelDropPositions, javax.swing.BoxLayout.PAGE_AXIS));

        btnConfigProfiles.setText("Set");
        btnConfigProfiles.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnConfigProfilesActionPerformed(evt);
            }
        });

        btnMapping.setText("Map");

        comboProfiles.setModel(new javax.swing.DefaultComboBoxModel<>(new String[] { "Item 1", "Item 2", "Item 3", "Item 4" }));
        comboProfiles.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                comboProfilesActionPerformed(evt);
            }
        });

        jLabel1.setText("Profil:");

        btnReloadProfiles.setText("Reload");

        chkSilentMode.setText("Tryb cichy");
        chkSilentMode.setToolTipText("Włącz tryb cichy, aby wyciszyć automatyczne komunikaty statusu podczas operacji takich jak: \n• wczytywanie plików dokumentów, \n• import plików pozycji, • przeciąganie wielu plików (batch). \n\n Gdy tryb cichy jest aktywny:\n ✔ Pasek statusu nie będzie aktualizowany automatycznie przy tych operacjach.\n ✔ Nadal możesz ręcznie odświeżyć status, klikając przycisk „Reload”.\n\n Wyłącz tryb cichy, aby widzieć bieżące informacje o postępie i mapowaniu w pasku statusu.");

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(getContentPane());
        getContentPane().setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, layout.createSequentialGroup()
                .addGap(19, 19, 19)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.TRAILING)
                    .addGroup(javax.swing.GroupLayout.Alignment.LEADING, layout.createSequentialGroup()
                        .addComponent(lblPozycje)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                        .addComponent(btnImportPositions))
                    .addComponent(panelDrop, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(jScrollPane1, javax.swing.GroupLayout.Alignment.LEADING, javax.swing.GroupLayout.DEFAULT_SIZE, 998, Short.MAX_VALUE)
                    .addComponent(jScrollPane2, javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(panelDropPositions, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(chkSilentMode)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                        .addComponent(btnLoadCSV)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnImport)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnShowPositions)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                        .addComponent(btnMapping, javax.swing.GroupLayout.PREFERRED_SIZE, 63, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnConfigProfiles, javax.swing.GroupLayout.PREFERRED_SIZE, 63, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(lblInfo, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(progressBar, javax.swing.GroupLayout.PREFERRED_SIZE, 310, javax.swing.GroupLayout.PREFERRED_SIZE)))
                .addGap(24, 24, 24))
            .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, layout.createSequentialGroup()
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                .addComponent(jLabel1)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(comboProfiles, javax.swing.GroupLayout.PREFERRED_SIZE, 132, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addComponent(btnReloadProfiles)
                .addGap(26, 26, 26))
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(btnLoadCSV)
                    .addComponent(btnImport)
                    .addComponent(btnShowPositions)
                    .addComponent(btnConfigProfiles)
                    .addComponent(btnMapping)
                    .addComponent(chkSilentMode))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(comboProfiles, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(jLabel1)
                    .addComponent(btnReloadProfiles))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(panelDrop, javax.swing.GroupLayout.PREFERRED_SIZE, 40, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(jScrollPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 143, Short.MAX_VALUE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(lblPozycje)
                    .addComponent(btnImportPositions))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(panelDropPositions, javax.swing.GroupLayout.PREFERRED_SIZE, 40, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(18, 18, 18)
                .addComponent(jScrollPane2, javax.swing.GroupLayout.PREFERRED_SIZE, 115, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(13, 13, 13)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                    .addComponent(progressBar, javax.swing.GroupLayout.DEFAULT_SIZE, 20, Short.MAX_VALUE)
                    .addComponent(lblInfo, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
                .addContainerGap())
        );

        pack();
    }// </editor-fold>//GEN-END:initComponents


    private void btnLoadCSVActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnLoadCSVActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_btnLoadCSVActionPerformed

    private void btnConfigProfilesActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnConfigProfilesActionPerformed

        ProfileConfigForm form = new ProfileConfigForm();
        form.setVisible(true);

        // Ustaw aktualny profil z MainForm i od razu wczytaj
        String selected = (String) comboProfiles.getSelectedItem();
        if (selected != null && !selected.trim().isEmpty()) {
            SwingUtilities.invokeLater(() -> form.selectAndLoadProfile(selected));
        }


    }//GEN-LAST:event_btnConfigProfilesActionPerformed

    private void btnImportActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnImportActionPerformed

        // ====== PEŁNA METODA + POMOCNIKI ======
        if (currentMapping == null) {
            JOptionPane.showMessageDialog(this, "Najpierw wykonaj mapowanie kolumn!");
            return;
        }

        String profileName = (String) comboProfiles.getSelectedItem();
        if (profileName == null) {
            JOptionPane.showMessageDialog(this, "Wybierz profil!");
            return;
        }

        try (Connection conn = OracleConnectionManager.getConnection()) {
            Map<String, Object> profile = JsonProfileManager.loadProfile(profileName);

            @SuppressWarnings("unchecked")
            Map<String, String> paramNaglowekSaved = (Map<String, String>) profile.get("parametryNaglowek");
            @SuppressWarnings("unchecked")
            Map<String, String> paramPozycjeSaved = (Map<String, String>) profile.get("parametryPozycje");

            String funNaglowek = JsonProfileManager.getHeaderFunction(profile);
            String funPozycje = JsonProfileManager.getPositionsFunction(profile);

            if (funNaglowek == null || funNaglowek.isBlank()) {
                JOptionPane.showMessageDialog(this, "W profilu nie zapisano funkcji dla nagłówka.");
                return;
            }
            if (funPozycje == null || funPozycje.isBlank()) {
                JOptionPane.showMessageDialog(this, "W profilu nie zapisano funkcji dla pozycji.");
                return;
            }

            // >>> METADATA (kolejność, typy, czy funkcja/procedura)
            OracleMetadataUtils.SubprogramMeta metaNag = OracleMetadataUtils.getSubprogramMeta(funNaglowek);
            OracleMetadataUtils.SubprogramMeta metaPoz = OracleMetadataUtils.getSubprogramMeta(funPozycje);

            // >>> UPPERCASE dla kluczy map parametrów (tylko NAZWY PARAMETRÓW!)
            Map<String, String> paramNaglowek = toUpperKeys(paramNaglowekSaved);
            Map<String, String> paramPozycje = toUpperKeys(paramPozycjeSaved);

            // >>> Parametr podprogramu pozycji, który niesie ID nagłówka (z profilu lub fallback)
            String idParamFromProfile = JsonProfileManager.getPositionsIdDokParam(profile);
            String idParamUpper = (idParamFromProfile == null || idParamFromProfile.isBlank())
                    ? detectIdParamForPositions(metaPoz) // fallback
                    : idParamFromProfile.toUpperCase(Locale.ROOT);

            if (idParamUpper == null || idParamUpper.isBlank()) {
                JOptionPane.showMessageDialog(this,
                        "Nie wskazano parametru ID dla pozycji. Ustaw 'Parametr linkujący (pozycje) → ID nagłówka' w profilu.");
                return;
            }

            System.out.println("Parametr ID dla pozycji (z profilu/fallback): " + idParamUpper);

            // --------------------------------------------------------------------
            // [MOD B] Pobranie kontekstu DB z profilu: schema/package/usePackage
            // --------------------------------------------------------------------
            String schemaUpper = null;
            String packageUpper = null;
            boolean usePackage = true; // domyślnie TRUE (pakiet używany)

            Object schemaObj = profile.get("schema");
            if (schemaObj instanceof String && !((String) schemaObj).isBlank()) {
                schemaUpper = ((String) schemaObj).trim().toUpperCase(Locale.ROOT);
            }
            Object pkgObj = profile.get("package");
            if (pkgObj instanceof String && !((String) pkgObj).isBlank()) {
                packageUpper = ((String) pkgObj).trim().toUpperCase(Locale.ROOT);
            }
            Object usePkgObj = profile.get("usePackage");
            if (usePkgObj instanceof Boolean) {
                usePackage = (Boolean) usePkgObj;
            } else if (usePkgObj instanceof String) {
                usePackage = Boolean.parseBoolean(((String) usePkgObj).trim());
            }

// --------------------------------------------------------------------
// [MOD B-FALLBACK] profil legacy: schema/package/usePackage w "parametryNaglowek"
// jeśli top-level (schema/package/usePackage) nie ma – czytaj z __SCHEMA__/__PACKAGE__/__USE_PACKAGE__
// --------------------------------------------------------------------
            if ((schemaUpper == null || schemaUpper.isBlank()) && paramNaglowekSaved != null) {
                String s = paramNaglowekSaved.get("__SCHEMA__");
                if (s != null && !s.isBlank()) {
                    schemaUpper = s.trim().toUpperCase(Locale.ROOT);
                }
            }
            if ((packageUpper == null || packageUpper.isBlank()) && paramNaglowekSaved != null) {
                String p = paramNaglowekSaved.get("__PACKAGE__");
                if (p != null && !p.isBlank()) {
                    packageUpper = p.trim().toUpperCase(Locale.ROOT);
                }
            }
            if (paramNaglowekSaved != null) {
                String u = paramNaglowekSaved.get("__USE_PACKAGE__");
                if (u != null && !u.isBlank()) {
                    // jeśli top-level nie było, albo chcesz wymusić czytanie legacy:
                    usePackage = Boolean.parseBoolean(u.trim());
                }
            }

// (opcjonalnie, ale zalecane do diagnostyki)
            System.out.println("Kontekst z profilu: schema=" + schemaUpper + ", package=" + (packageUpper == null ? "<brak>" : packageUpper));

            int imported = 0;
            conn.setAutoCommit(false); // transakcja per dokument — commit/rollback w pętli niżej

            for (int i = 0; i < tableModel.getRowCount(); i++) {
                if (!Boolean.TRUE.equals(tableModel.getValueAt(i, 0))) {
                    continue;
                }

                imported++;

                String docKey = useDocIdForFiltering
                        ? String.valueOf(tableModel.getValueAt(i, tableModel.getColumnCount() - 1))
                        : getMappedValue(i, linkColumnForDocuments);

                System.out.println("\n=== START IMPORTU DOKUMENTU ===");
                System.out.println("Dokument: " + docKey);

                try {
                    // ---------------------------------------
                    // 1) NAGŁÓWEK: podgląd + realne wykonanie
                    // ---------------------------------------

                    // --------------------------------------------------------------------
                    // [MOD B] Budowa FQCN z profilu (schema/package/usePackage)
                    // Fallback pakietu: gdy usePackage=TRUE i 'package' pusty → metaNag.packageName
                    // Jeśli 'schema' puste → wywołanie bez prefiksu schematu (current schema/synonim).
                    // --------------------------------------------------------------------
                    String effectivePackageNag = (usePackage)
                            ? ((packageUpper != null && !packageUpper.isBlank()) ? packageUpper : metaNag.packageName)
                            : null;

                    String fqNag = (usePackage)
                            ? ((schemaUpper != null && !schemaUpper.isBlank()) ? (schemaUpper + ".") : "")
                            + ((effectivePackageNag != null && !effectivePackageNag.isBlank()) ? (effectivePackageNag + ".") : "")
                            + funNaglowek
                            : ((schemaUpper != null && !schemaUpper.isBlank()) ? (schemaUpper + ".") : "")
                            + funNaglowek;

                    System.out.println("FQCN (nagłówek) z profilu: " + fqNag);

                    String callNaglowek = metaNag.isFunction
                            ? buildFunctionCallWithOut(fqNag, metaNag.params.size())
                            : buildProcedureOrFunctionCall(fqNag, metaNag.params.size(), false);

                    System.out.println("JDBC CALL (nagłówek): " + callNaglowek);

                    @SuppressWarnings("unchecked")
                    Map<String, String> docMap = (currentMapping != null && currentMapping.get("dokumenty") instanceof Map)
                            ? (Map<String, String>) currentMapping.get("dokumenty")
                            : Collections.emptyMap();

                    // Podgląd wartości wejściowych
                    List<String> previewValsNag = new ArrayList<>();
                    for (OracleMetadataUtils.ParamMeta p : metaNag.params) {
                        String paramUpper = (p.name == null) ? null : p.name.toUpperCase(Locale.ROOT);

                        String profileCol = (paramUpper == null) ? null : paramNaglowek.get(paramUpper);
                        String fileCol = (profileCol == null || "BRAK".equals(profileCol)) ? null : docMap.get(profileCol);
                        String rawValue = (fileCol == null || "BRAK".equals(fileCol)) ? null : getMappedValue(i, fileCol);

                        String sqlValue;
                        if ("IN_DATA".equals(paramUpper)) {
                            sqlValue = (rawValue == null || rawValue.isBlank())
                                    ? "sysdate"
                                    : "to_date('" + rawValue.replace("'", "''") + "','YYYY.MM.DD HH24:MI:SS')";
                        } else if (rawValue != null && isNumeric(rawValue.replace(",", "."))) {
                            sqlValue = rawValue.replace(",", ".");
                        } else {
                            sqlValue = (rawValue == null) ? "null" : "'" + rawValue.replace("'", "''") + "'";
                        }

                        System.out.printf("PREVIEW[NAG]: %s -> profil: %s -> plik: %s -> val: %s -> SQL: %s%n",
                                p.name, profileCol, fileCol, rawValue, sqlValue);

                        previewValsNag.add(sqlValue);
                    }

                    String plsqlPreviewNag = metaNag.isFunction
                            ? "DECLARE x NUMBER; BEGIN x := " + fqNag + "(" + String.join(", ", previewValsNag) + "); END;"
                            : "BEGIN " + fqNag + "(" + String.join(", ", previewValsNag) + "); END;";
                    System.out.println("PL/SQL PREVIEW (nagłówek):");
                    System.out.println(plsqlPreviewNag);

                    // >>> REALNE WYKONANIE nagłówka
                    Integer idDok = null;
                    try (java.sql.CallableStatement csNag = conn.prepareCall(callNaglowek)) {
                        int bindIdx = 1;

                        if (metaNag.isFunction) {
                            csNag.registerOutParameter(bindIdx, java.sql.Types.NUMERIC);
                            bindIdx++;
                        }

                        for (OracleMetadataUtils.ParamMeta p : metaNag.params) {
                            String pNameU = p.name.toUpperCase(Locale.ROOT);
                            String inOut = (p.inOut == null) ? "IN" : p.inOut.toUpperCase(Locale.ROOT);

                            String profileCol = paramNaglowek.get(pNameU);
                            String fileCol = (profileCol == null || "BRAK".equalsIgnoreCase(profileCol)) ? null : docMap.get(profileCol);
                            String value = (fileCol == null || "BRAK".equalsIgnoreCase(fileCol)) ? null : getMappedValue(i, fileCol);

                            if (inOut.contains("IN")) {
                                // Bindowanie wartości IN
                                bindParamByType(csNag, bindIdx, p.dataType, pNameU, value);
                            }
                            if (inOut.contains("OUT")) {
                                // Rejestracja OUT (dla procedury/IN OUT)
                                csNag.registerOutParameter(bindIdx, toSqlType(p.dataType));
                            }
                            bindIdx++;
                        }

                        csNag.execute();

                        if (metaNag.isFunction) {
                            int v = csNag.getInt(1);
                            idDok = csNag.wasNull() ? null : v;
                        } else {
                            // Szukamy pierwszego OUT NUMERIC — traktujemy jako ID nagłówka
                            idDok = extractFirstNumericOut(csNag, metaNag, /*firstBindIndex=*/ 1);
                        }

                        System.out.println(">>> ID nagłówka (Oracle): " + idDok);
                        if (idDok == null) {
                            throw new IllegalStateException("Nie udało się uzyskać ID nagłówka z Oracle (NULL).");
                        }
                    }

                    // ---------------------------------------
                    // 2) POZYCJE: podgląd + realne wykonanie z ID nagłówka
                    // ---------------------------------------
                    @SuppressWarnings("unchecked")
                    List<Map<String, String>> pozycje = allPositionsByDoc.getOrDefault(docKey, new ArrayList<>());
                    if (pozycje.isEmpty()) {
                        System.out.println("Brak pozycji – zaimportowano tylko nagłówek (ID_DOK=" + idDok + ")");
                        conn.commit();
                        System.out.println("=== KONIEC IMPORTU DOKUMENTU ===");
                        continue;
                    }

                    // Walidacja: czy wskazany parametr ID istnieje w metadanych pozycji
                    boolean existsInPoz = metaPoz.params.stream()
                            .anyMatch(p -> p.name != null && p.name.equalsIgnoreCase(idParamUpper));
                    if (!existsInPoz) {
                        throw new IllegalStateException("Parametr '" + idParamUpper + "' nie występuje w podprogramie pozycji (" + funPozycje + ").");
                    }

                    System.out.println("=== IMPORT POZYCJI (ID_DOK=" + idDok + ", param=" + idParamUpper + ") ===");

                    @SuppressWarnings("unchecked")
                    Map<String, String> posMapBase = (currentMapping != null && currentMapping.get("pozycje") instanceof Map)
                            ? (Map<String, String>) currentMapping.get("pozycje")
                            : Collections.emptyMap();

                    // --------------------------------------------------------------------
                    // [MOD B] Budowa FQCN pozycji z profilu (schema/package/usePackage)
                    // Fallback pakietu: gdy usePackage=TRUE i 'package' pusty → metaPoz.packageName
                    // --------------------------------------------------------------------
                    String effectivePackagePoz = (usePackage)
                            ? ((packageUpper != null && !packageUpper.isBlank()) ? packageUpper : metaPoz.packageName)
                            : null;

                    String fqPoz = (usePackage)
                            ? ((schemaUpper != null && !schemaUpper.isBlank()) ? (schemaUpper + ".") : "")
                            + ((effectivePackagePoz != null && !effectivePackagePoz.isBlank()) ? (effectivePackagePoz + ".") : "")
                            + funPozycje
                            : ((schemaUpper != null && !schemaUpper.isBlank()) ? (schemaUpper + ".") : "")
                            + funPozycje;

                    System.out.println("FQCN (pozycja) z profilu: " + fqPoz);

                    String callPozBase = metaPoz.isFunction
                            ? buildFunctionCallWithOut(fqPoz, metaPoz.params.size())
                            : buildProcedureOrFunctionCall(fqPoz, metaPoz.params.size(), false);

                    for (Map<String, String> poz : pozycje) {
                        System.out.println("JDBC CALL (pozycja): " + callPozBase);

                        // Podgląd wartości wejściowych
                        List<String> previewValsPoz = new ArrayList<>();
                        for (OracleMetadataUtils.ParamMeta p : metaPoz.params) {
                            String pU = (p.name == null) ? null : p.name.toUpperCase(Locale.ROOT);

                            String rawValue;
                            if (idParamUpper.equals(pU)) {
                                rawValue = String.valueOf(idDok);
                            } else {
                                String profileCol = (pU == null) ? null : paramPozycje.get(pU);
                                String fileCol = (profileCol == null || "BRAK".equalsIgnoreCase(profileCol)) ? null : posMapBase.get(profileCol);
                                rawValue = (fileCol == null || "BRAK".equalsIgnoreCase(fileCol)) ? null : poz.get(fileCol);
                            }

                            String sqlValue;
                            if (idParamUpper.equals(pU)) {
                                sqlValue = rawValue; // ID bez cudzysłowów
                            } else if (rawValue != null && isNumeric(rawValue.replace(",", "."))) {
                                sqlValue = rawValue.replace(",", ".");
                            } else if ("IN_DATA".equals(pU)) {
                                sqlValue = (rawValue == null || rawValue.isBlank())
                                        ? "null"
                                        : "to_date('" + rawValue.replace("'", "''") + "','YYYY.MM.DD HH24:MI:SS')";
                            } else {
                                sqlValue = (rawValue == null) ? "null" : "'" + rawValue.replace("'", "''") + "'";
                            }

                            System.out.printf("PREVIEW[POZ]: %s -> val: %s -> SQL: %s%n", p.name, rawValue, sqlValue);
                            previewValsPoz.add(sqlValue);
                        }

                        String plsqlPreviewPoz = metaPoz.isFunction
                                ? "DECLARE y NUMBER; BEGIN y := " + fqPoz + "(" + String.join(", ", previewValsPoz) + "); END;"
                                : "BEGIN " + fqPoz + "(" + String.join(", ", previewValsPoz) + "); END;";
                        System.out.println("PL/SQL PREVIEW (pozycja):");
                        System.out.println(plsqlPreviewPoz);

                        // >>> REALNE WYKONANIE pozycji
                        try (java.sql.CallableStatement csPoz = conn.prepareCall(callPozBase)) {
                            int bindIdx = 1;

                            if (metaPoz.isFunction) {
                                csPoz.registerOutParameter(bindIdx, java.sql.Types.NUMERIC);
                                bindIdx++;
                            }

                            for (OracleMetadataUtils.ParamMeta p : metaPoz.params) {
                                String pU = p.name.toUpperCase(Locale.ROOT);
                                String inOut = (p.inOut == null) ? "IN" : p.inOut.toUpperCase(Locale.ROOT);

                                String value;
                                if (idParamUpper.equals(pU)) {
                                    value = (idDok == null) ? null : String.valueOf(idDok);
                                } else {
                                    String profileCol = paramPozycje.get(pU);
                                    String fileCol = (profileCol == null || "BRAK".equalsIgnoreCase(profileCol)) ? null : posMapBase.get(profileCol);
                                    value = (fileCol == null || "BRAK".equalsIgnoreCase(fileCol)) ? null : poz.get(fileCol);
                                }

                                if (inOut.contains("IN")) {
                                    bindParamByType(csPoz, bindIdx, p.dataType, pU, value);
                                }
                                if (inOut.contains("OUT")) {
                                    csPoz.registerOutParameter(bindIdx, toSqlType(p.dataType));
                                }
                                bindIdx++;
                            }

                            csPoz.execute();

                            if (metaPoz.isFunction) {
                                int ret = csPoz.getInt(1);
                                System.out.println("Funkcja pozycji zwróciła: " + (csPoz.wasNull() ? null : ret));
                            }
                        }
                    }

                    // PART2 (Twoja druga część — bez zmian w logice commit/rollback)
                    conn.commit();
                    System.out.println("=== KONIEC IMPORTU DOKUMENTU ===");

                } catch (Exception docEx) {
                    System.err.println("Błąd importu dokumentu '" + docKey + "': " + docEx.getMessage());
                    docEx.printStackTrace();
                    try {
                        conn.rollback();
                    } catch (Exception ignore) {
                    }
                    // Kontynuujemy następny dokument
                }
            }

            JOptionPane.showMessageDialog(this, "Import zakończony. Zaimportowano " + imported + " dokumentów.");

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd importu: " + ex.getMessage());
            ex.printStackTrace();
        }
    }

    /*
        // ====== PEŁNA METODA + POMOCNIKI ======
        if (currentMapping == null) {
            JOptionPane.showMessageDialog(this, "Najpierw wykonaj mapowanie kolumn!");
            return;
        }

        String profileName = (String) comboProfiles.getSelectedItem();
        if (profileName == null) {
            JOptionPane.showMessageDialog(this, "Wybierz profil!");
            return;
        }

        try (Connection conn = OracleConnectionManager.getConnection()) {
            Map<String, Object> profile = JsonProfileManager.loadProfile(profileName);

            @SuppressWarnings("unchecked")
            Map<String, String> paramNaglowekSaved = (Map<String, String>) profile.get("parametryNaglowek");
            @SuppressWarnings("unchecked")
            Map<String, String> paramPozycjeSaved = (Map<String, String>) profile.get("parametryPozycje");

            String funNaglowek = JsonProfileManager.getHeaderFunction(profile);
            String funPozycje = JsonProfileManager.getPositionsFunction(profile);

            if (funNaglowek == null || funNaglowek.isBlank()) {
                JOptionPane.showMessageDialog(this, "W profilu nie zapisano funkcji dla nagłówka.");
                return;
            }
            if (funPozycje == null || funPozycje.isBlank()) {
                JOptionPane.showMessageDialog(this, "W profilu nie zapisano funkcji dla pozycji.");
                return;
            }

            // >>> METADATA (kolejność, typy, czy funkcja/procedura)
            OracleMetadataUtils.SubprogramMeta metaNag = OracleMetadataUtils.getSubprogramMeta(funNaglowek);
            OracleMetadataUtils.SubprogramMeta metaPoz = OracleMetadataUtils.getSubprogramMeta(funPozycje);

            // >>> UPPERCASE dla kluczy map parametrów (tylko NAZWY PARAMETRÓW!)
            Map<String, String> paramNaglowek = toUpperKeys(paramNaglowekSaved);
            Map<String, String> paramPozycje = toUpperKeys(paramPozycjeSaved);

            // >>> Parametr podprogramu pozycji, który niesie ID nagłówka (z profilu lub fallback)
            String idParamFromProfile = JsonProfileManager.getPositionsIdDokParam(profile);
            String idParamUpper = (idParamFromProfile == null || idParamFromProfile.isBlank())
                    ? detectIdParamForPositions(metaPoz) // fallback
                    : idParamFromProfile.toUpperCase(Locale.ROOT);

            if (idParamUpper == null || idParamUpper.isBlank()) {
                JOptionPane.showMessageDialog(this,
                        "Nie wskazano parametru ID dla pozycji. Ustaw 'Parametr linkujący (pozycje) → ID nagłówka' w profilu.");
                return;
            }

            System.out.println("Parametr ID dla pozycji (z profilu/fallback): " + idParamUpper);

            int imported = 0;
            conn.setAutoCommit(false); // transakcja per dokument — commit/rollback w pętli niżej

            for (int i = 0; i < tableModel.getRowCount(); i++) {
                if (!Boolean.TRUE.equals(tableModel.getValueAt(i, 0))) {
                    continue;
                }

                imported++;

                String docKey = useDocIdForFiltering
                        ? String.valueOf(tableModel.getValueAt(i, tableModel.getColumnCount() - 1))
                        : getMappedValue(i, linkColumnForDocuments);

                System.out.println("\n=== START IMPORTU DOKUMENTU ===");
                System.out.println("Dokument: " + docKey);

                try {
                    // ---------------------------------------
                    // 1) NAGŁÓWEK: podgląd + realne wykonanie
                    // ---------------------------------------
                    String fqNag = "BAZA_BPSC." + metaNag.packageName + "." + funNaglowek;

                    String callNaglowek = metaNag.isFunction
                            ? buildFunctionCallWithOut(fqNag, metaNag.params.size())
                            : buildProcedureOrFunctionCall(fqNag, metaNag.params.size(), false);

                    System.out.println("JDBC CALL (nagłówek): " + callNaglowek);

                    @SuppressWarnings("unchecked")
                    Map<String, String> docMap = (currentMapping != null && currentMapping.get("dokumenty") instanceof Map)
                            ? (Map<String, String>) currentMapping.get("dokumenty")
                            : Collections.emptyMap();

                    // Podgląd wartości wejściowych
                    List<String> previewValsNag = new ArrayList<>();
                    for (OracleMetadataUtils.ParamMeta p : metaNag.params) {
                        String paramUpper = (p.name == null) ? null : p.name.toUpperCase(Locale.ROOT);

                        String profileCol = (paramUpper == null) ? null : paramNaglowek.get(paramUpper);
                        String fileCol = (profileCol == null || "BRAK".equals(profileCol)) ? null : docMap.get(profileCol);
                        String rawValue = (fileCol == null || "BRAK".equals(fileCol)) ? null : getMappedValue(i, fileCol);

                        String sqlValue;
                        if ("IN_DATA".equals(paramUpper)) {
                            sqlValue = (rawValue == null || rawValue.isBlank())
                                    ? "sysdate"
                                    : "to_date('" + rawValue.replace("'", "''") + "','YYYY.MM.DD HH24:MI:SS')";
                        } else if (rawValue != null && isNumeric(rawValue.replace(",", "."))) {
                            sqlValue = rawValue.replace(",", ".");
                        } else {
                            sqlValue = (rawValue == null) ? "null" : "'" + rawValue.replace("'", "''") + "'";
                        }

                        System.out.printf("PREVIEW[NAG]: %s -> profil: %s -> plik: %s -> val: %s -> SQL: %s%n",
                                p.name, profileCol, fileCol, rawValue, sqlValue);

                        previewValsNag.add(sqlValue);
                    }

                    String plsqlPreviewNag = metaNag.isFunction
                            ? "DECLARE x NUMBER; BEGIN x := " + fqNag + "(" + String.join(", ", previewValsNag) + "); END;"
                            : "BEGIN " + fqNag + "(" + String.join(", ", previewValsNag) + "); END;";
                    System.out.println("PL/SQL PREVIEW (nagłówek):");
                    System.out.println(plsqlPreviewNag);

                    // >>> REALNE WYKONANIE nagłówka
                    Integer idDok = null;
                    try (java.sql.CallableStatement csNag = conn.prepareCall(callNaglowek)) {
                        int bindIdx = 1;

                        if (metaNag.isFunction) {
                            csNag.registerOutParameter(bindIdx, java.sql.Types.NUMERIC);
                            bindIdx++;
                        }

                        for (OracleMetadataUtils.ParamMeta p : metaNag.params) {
                            String pNameU = p.name.toUpperCase(Locale.ROOT);
                            String inOut = (p.inOut == null) ? "IN" : p.inOut.toUpperCase(Locale.ROOT);

                            String profileCol = paramNaglowek.get(pNameU);
                            String fileCol = (profileCol == null || "BRAK".equalsIgnoreCase(profileCol)) ? null : docMap.get(profileCol);
                            String value = (fileCol == null || "BRAK".equalsIgnoreCase(fileCol)) ? null : getMappedValue(i, fileCol);

                            if (inOut.contains("IN")) {
                                // Bindowanie wartości IN
                                bindParamByType(csNag, bindIdx, p.dataType, pNameU, value);
                            }
                            if (inOut.contains("OUT")) {
                                // Rejestracja OUT (dla procedury/IN OUT)
                                csNag.registerOutParameter(bindIdx, toSqlType(p.dataType));
                            }
                            bindIdx++;
                        }

                        csNag.execute();

                        if (metaNag.isFunction) {
                            int v = csNag.getInt(1);
                            idDok = csNag.wasNull() ? null : v;
                        } else {
                            // Szukamy pierwszego OUT NUMERIC — traktujemy jako ID nagłówka
                           idDok = extractFirstNumericOut(csNag, metaNag, /*firstBindIndex=*/// 1);
    /*             }

                        System.out.println(">>> ID nagłówka (Oracle): " + idDok);
                        if (idDok == null) {
                            throw new IllegalStateException("Nie udało się uzyskać ID nagłówka z Oracle (NULL).");
                        }
                    }

                    // ---------------------------------------
                    // 2) POZYCJE: podgląd + realne wykonanie z ID nagłówka
                    // ---------------------------------------
                    @SuppressWarnings("unchecked")
                    List<Map<String, String>> pozycje = allPositionsByDoc.getOrDefault(docKey, new ArrayList<>());
                    if (pozycje.isEmpty()) {
                        System.out.println("Brak pozycji – zaimportowano tylko nagłówek (ID_DOK=" + idDok + ")");
                        conn.commit();
                        System.out.println("=== KONIEC IMPORTU DOKUMENTU ===");
                        continue;
                    }

                    // Walidacja: czy wskazany parametr ID istnieje w metadanych pozycji
                    boolean existsInPoz = metaPoz.params.stream()
                            .anyMatch(p -> p.name != null && p.name.equalsIgnoreCase(idParamUpper));
                    if (!existsInPoz) {
                        throw new IllegalStateException("Parametr '" + idParamUpper + "' nie występuje w podprogramie pozycji (" + funPozycje + ").");
                    }

                    System.out.println("=== IMPORT POZYCJI (ID_DOK=" + idDok + ", param=" + idParamUpper + ") ===");

                    @SuppressWarnings("unchecked")
                    Map<String, String> posMapBase = (currentMapping != null && currentMapping.get("pozycje") instanceof Map)
                            ? (Map<String, String>) currentMapping.get("pozycje")
                            : Collections.emptyMap();

                    String fqPoz = "BAZA_BPSC." + metaPoz.packageName + "." + funPozycje;
                    String callPozBase = metaPoz.isFunction
                            ? buildFunctionCallWithOut(fqPoz, metaPoz.params.size())
                            : buildProcedureOrFunctionCall(fqPoz, metaPoz.params.size(), false);

                    for (Map<String, String> poz : pozycje) {
                        System.out.println("JDBC CALL (pozycja): " + callPozBase);

                        // Podgląd wartości wejściowych
                        List<String> previewValsPoz = new ArrayList<>();
                        for (OracleMetadataUtils.ParamMeta p : metaPoz.params) {
                            String pU = (p.name == null) ? null : p.name.toUpperCase(Locale.ROOT);

                            String rawValue;
                            if (idParamUpper.equals(pU)) {
                                rawValue = String.valueOf(idDok);
                            } else {
                                String profileCol = (pU == null) ? null : paramPozycje.get(pU);
                                String fileCol = (profileCol == null || "BRAK".equalsIgnoreCase(profileCol)) ? null : posMapBase.get(profileCol);
                                rawValue = (fileCol == null || "BRAK".equalsIgnoreCase(fileCol)) ? null : poz.get(fileCol);
                            }

                            String sqlValue;
                            if (idParamUpper.equals(pU)) {
                                sqlValue = rawValue; // ID bez cudzysłowów
                            } else if (rawValue != null && isNumeric(rawValue.replace(",", "."))) {
                                sqlValue = rawValue.replace(",", ".");
                            } else if ("IN_DATA".equals(pU)) {
                                sqlValue = (rawValue == null || rawValue.isBlank())
                                        ? "null"
                                        : "to_date('" + rawValue.replace("'", "''") + "','YYYY.MM.DD HH24:MI:SS')";
                            } else {
                                sqlValue = (rawValue == null) ? "null" : "'" + rawValue.replace("'", "''") + "'";
                            }

                            System.out.printf("PREVIEW[POZ]: %s -> val: %s -> SQL: %s%n", p.name, rawValue, sqlValue);
                            previewValsPoz.add(sqlValue);
                        }

                        String plsqlPreviewPoz = metaPoz.isFunction
                                ? "DECLARE y NUMBER; BEGIN y := " + fqPoz + "(" + String.join(", ", previewValsPoz) + "); END;"
                                : "BEGIN " + fqPoz + "(" + String.join(", ", previewValsPoz) + "); END;";
                        System.out.println("PL/SQL PREVIEW (pozycja):");
                        System.out.println(plsqlPreviewPoz);

                        // >>> REALNE WYKONANIE pozycji
                        try (java.sql.CallableStatement csPoz = conn.prepareCall(callPozBase)) {
                            int bindIdx = 1;

                            if (metaPoz.isFunction) {
                                csPoz.registerOutParameter(bindIdx, java.sql.Types.NUMERIC);
                                bindIdx++;
                            }

                            for (OracleMetadataUtils.ParamMeta p : metaPoz.params) {
                                String pU = p.name.toUpperCase(Locale.ROOT);
                                String inOut = (p.inOut == null) ? "IN" : p.inOut.toUpperCase(Locale.ROOT);

                                String value;
                                if (idParamUpper.equals(pU)) {
                                    value = (idDok == null) ? null : String.valueOf(idDok);
                                } else {
                                    String profileCol = paramPozycje.get(pU);
                                    String fileCol = (profileCol == null || "BRAK".equalsIgnoreCase(profileCol)) ? null : posMapBase.get(profileCol);
                                    value = (fileCol == null || "BRAK".equalsIgnoreCase(fileCol)) ? null : poz.get(fileCol);
                                }

                                if (inOut.contains("IN")) {
                                    bindParamByType(csPoz, bindIdx, p.dataType, pU, value);
                                }
                                if (inOut.contains("OUT")) {
                                    csPoz.registerOutParameter(bindIdx, toSqlType(p.dataType));
                                }
                                bindIdx++;
                            }

                            csPoz.execute();

                            if (metaPoz.isFunction) {
                                int ret = csPoz.getInt(1);
                                System.out.println("Funkcja pozycji zwróciła: " + (csPoz.wasNull() ? null : ret));
                            }
                        }
                    }

                    conn.commit();
                    System.out.println("=== KONIEC IMPORTU DOKUMENTU ===");

                } catch (Exception docEx) {
                    System.err.println("Błąd importu dokumentu '" + docKey + "': " + docEx.getMessage());
                    docEx.printStackTrace();
                    try {
                        conn.rollback();
                    } catch (Exception ignore) {
                    }
                    // Kontynuujemy następny dokument
                }
            }

            JOptionPane.showMessageDialog(this, "Import zakończony. Zaimportowano " + imported + " dokumentów.");

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd importu: " + ex.getMessage());
            ex.printStackTrace();
        }
    }
     */
// ====== POMOCNICZE METODY, potrzebne żeby metoda wyżej kompilowała się ======
    /**
     * Fallback: wskazuje parametr podprogramu pozycji, do którego wstawimy ID
     * nagłówka.
     */
    private String detectIdParamForPositions(OracleMetadataUtils.SubprogramMeta metaPoz) {
        if (metaPoz == null || metaPoz.params == null || metaPoz.params.isEmpty()) {
            return null;
        }

        // 1) Preferuj dokładnie IN_ID_DOK
        for (OracleMetadataUtils.ParamMeta p : metaPoz.params) {
            if (p.name != null && "IN_ID_DOK".equalsIgnoreCase(p.name)) {
                return p.name.toUpperCase(Locale.ROOT);
            }
        }
        // 2) Nazwa zawiera ID i DOK
        for (OracleMetadataUtils.ParamMeta p : metaPoz.params) {
            if (p.name != null) {
                String n = p.name.toUpperCase(Locale.ROOT);
                if (n.contains("ID") && n.contains("DOK")) {
                    return n;
                }
            }
        }
        // 3) Pierwszy IN typu NUMBER
        for (OracleMetadataUtils.ParamMeta p : metaPoz.params) {
            String io = (p.inOut == null) ? "IN" : p.inOut.toUpperCase(Locale.ROOT);
            if (io.contains("IN") && p.dataType != null && p.dataType.equalsIgnoreCase("NUMBER")) {
                return p.name.toUpperCase(Locale.ROOT);
            }
        }
        // nie znaleziono
        return null;
    }

    /**
     * Normalizuje klucze mapy (nazwy parametrów) do UPPERCASE; wartości (nazwy
     * kolumn profilu) pozostają bez zmian.
     */
    private Map<String, String> toUpperKeys(Map<String, String> in) {
        Map<String, String> out = new LinkedHashMap<>();
        if (in == null) {
            return out;
        }
        for (Map.Entry<String, String> e : in.entrySet()) {
            String k = e.getKey();
            String v = e.getValue();
            if (k != null) {
                out.put(k.toUpperCase(Locale.ROOT), v);
            }
        }
        return out;
    }

    /**
     * Buduje wywołanie funkcji z OUT na pozycji 1: "{ ? = call
     * schema.package.func(?, ?, ...)}"
     */
    private String buildFunctionCallWithOut(String fullyQualifiedFuncName, int inParamsCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("{ ? = call ").append(fullyQualifiedFuncName).append("(");
        for (int i = 0; i < inParamsCount; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append("?");
        }
        sb.append(") }");
        return sb.toString();
    }

    /**
     * Buduje wywołanie procedury: "{ call schema.package.proc(?, ?, ...)}"
     */
    private String buildProcedureOrFunctionCall(String fullyQualifiedName, int paramsCount, boolean isFunction) {
        if (isFunction) {
            return buildFunctionCallWithOut(fullyQualifiedName, paramsCount);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("{ call ").append(fullyQualifiedName);
        if (paramsCount > 0) {
            sb.append('(');
            for (int i = 0; i < paramsCount; i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append('?');
            }
            sb.append(')');
        }
        sb.append(" }");
        return sb.toString();
    }

    /**
     * Bindowanie z użyciem typów z ALL_ARGUMENTS
     */
    private void bindParamByType(java.sql.CallableStatement cs, int idx, String oracleDataType, String paramName, String value) throws java.sql.SQLException {
        if (value == null || value.isBlank() || "BRAK".equalsIgnoreCase(value)) {
            switch (normalizeType(oracleDataType)) {
                case "NUMBER":
                case "INTEGER":
                    cs.setNull(idx, java.sql.Types.NUMERIC);
                    break;
                case "DATE":
                case "TIMESTAMP":
                    cs.setNull(idx, java.sql.Types.TIMESTAMP);
                    break;
                default:
                    cs.setNull(idx, java.sql.Types.VARCHAR);
            }
            return;
        }

        switch (normalizeType(oracleDataType)) {
            case "NUMBER":
            case "INTEGER":
                try {
                    cs.setBigDecimal(idx, new java.math.BigDecimal(value.replace(",", ".")));
                } catch (NumberFormatException nfe) {
                    cs.setNull(idx, java.sql.Types.NUMERIC);
                }
                break;
            case "DATE":
            case "TIMESTAMP":
                java.sql.Timestamp ts = tryParseTimestamp(value);
                if (ts != null) {
                    cs.setTimestamp(idx, ts);
                } else {
                    cs.setNull(idx, java.sql.Types.TIMESTAMP);
                }
                break;
            default:
                cs.setString(idx, value);
        }
    }

    /**
     * Mapowanie typu Oracle na typ JDBC do registerOutParameter
     */
    private int toSqlType(String oracleDataType) {
        String t = normalizeType(oracleDataType);
        switch (t) {
            case "NUMBER":
            case "INTEGER":
                return java.sql.Types.NUMERIC;
            case "DATE":
            case "TIMESTAMP":
                return java.sql.Types.TIMESTAMP;
            default:
                return java.sql.Types.VARCHAR;
        }
    }

    /**
     * Normalizacja typu Oracle
     */
    private String normalizeType(String t) {
        return (t == null) ? "" : t.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * Czy tekst jest liczbą (dla podglądu bez apostrofów)
     */
    private boolean isNumeric(String s) {
        try {
            new java.math.BigDecimal(s);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Parsowanie kilku typowych formatów dat
     */
    private java.sql.Timestamp tryParseTimestamp(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String[] patterns = {
            "yyyy.MM.dd HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy-MM-dd",
            "yyyy.MM.dd",};
        for (String p : patterns) {
            try {
                java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern(p);
                java.time.LocalDateTime ldt;
                if (p.length() <= 10) {
                    java.time.LocalDate d = java.time.LocalDate.parse(value, fmt);
                    ldt = d.atStartOfDay();
                } else {
                    ldt = java.time.LocalDateTime.parse(value, fmt);
                }
                return java.sql.Timestamp.valueOf(ldt);
            } catch (Exception ignore) {
            }
        }
        return null;
    }

    /**
     * Dla procedury nagłówka: znajdź pierwsze wyjście OUT typu NUMBER i je
     * zwróć jako ID
     */
    private Integer extractFirstNumericOut(java.sql.CallableStatement cs, OracleMetadataUtils.SubprogramMeta meta, int firstBindIndex) throws java.sql.SQLException {
        int idx = firstBindIndex;
        if (meta.isFunction) {
            // dla funkcji OUT (return) był na pozycji 1 i już odczytaliśmy — ale zostawiamy metodę uniwersalną
            idx = 2;
        }
        for (OracleMetadataUtils.ParamMeta p : meta.params) {
            String io = (p.inOut == null) ? "IN" : p.inOut.toUpperCase(Locale.ROOT);
            if (io.contains("OUT") && ("NUMBER".equalsIgnoreCase(p.dataType) || "INTEGER".equalsIgnoreCase(p.dataType))) {
                int v = cs.getInt(idx);
                return cs.wasNull() ? null : v;
            }
            idx++;
        }
        return null;
    }

    /**
     * Placeholder – jeśli procedura nagłówka nie jest funkcją, uzyskaj ID inną
     * drogą (np. przez OUT parametr albo SELECT po kontekście). Tu nieużywane,
     * zostawione dla kompat * (np. przez OUT parametr albo SELECT po
     * kontekście). Tu nieużywane, zostawione dla kompatybilności.
     */
    private int fetchIdFromContextOrReturn() {
        return -1;

    }//GEN-LAST:event_btnImportActionPerformed

    private void comboProfilesActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_comboProfilesActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_comboProfilesActionPerformed

    private void formWindowOpened(java.awt.event.WindowEvent evt) {//GEN-FIRST:event_formWindowOpened
        installDnDForTables();        // TODO add your handling code here:
    }//GEN-LAST:event_formWindowOpened

// Pobiera numer dokumentu z zaznaczonego wiersza, używając wybranej kolumny wiążącej
    private String getSelectedDocumentNumber() {
        int rowIndex = tblDocuments.getSelectedRow();
        return getMappedValue(rowIndex, linkColumnForDocuments);
    }

// Pobiera numer dokumentu z konkretnego wiersza, używając wybranej kolumny wiążącej
    private String getDocumentNumberFromRow(int rowIndex) {
        return getMappedValue(rowIndex, linkColumnForDocuments);
    }

    /*    private String getSelectedDocumentNumber() {
        for (int i = 0; i < tableModel.getColumnCount(); i++) {
            if (tableModel.getColumnName(i).equalsIgnoreCase("NumerDokumentu")
                    || tableModel.getColumnName(i).equalsIgnoreCase("Numer")) {
                return String.valueOf(tableModel.getValueAt(tblDocuments.getSelectedRow(), i)).trim();
            }
        }
        return "";
    }
// Pomocnicza metoda do pobrania numeru dokumentu z wiersza
private String getDocumentNumberFromRow(int rowIndex) {
    for (int col = 0; col < tableModel.getColumnCount(); col++) {
        String colName = tableModel.getColumnName(col);
        if (colName.equalsIgnoreCase("NumerDokumentu") || colName.equalsIgnoreCase("Numer")) {
            return String.valueOf(tableModel.getValueAt(rowIndex, col)).trim();
        }
    }
    return "";
}
     */
// Pobierz wartość z tabeli na podstawie nazwy kolumny
    private String getMappedValue(int rowIndex, String columnName) {
        for (int col = 0; col < tableModel.getColumnCount(); col++) {
            if (tableModel.getColumnName(col).equalsIgnoreCase(columnName)) {
                return String.valueOf(tableModel.getValueAt(rowIndex, col)).trim();
            }
        }
        return "";
    }

    /**
     * @param args the command line arguments
     */
    public static void main(String[] args) {
        // Tylko do testów GUI bez połączenia
        java.awt.EventQueue.invokeLater(() -> {
            new MainForm().setVisible(true);
        });
    }


    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnConfigProfiles;
    private javax.swing.JButton btnImport;
    private javax.swing.JButton btnImportPositions;
    private javax.swing.JButton btnLoadCSV;
    private javax.swing.JButton btnMapping;
    private javax.swing.JButton btnReloadProfiles;
    private javax.swing.JButton btnShowPositions;
    private javax.swing.JCheckBox chkSilentMode;
    private javax.swing.JComboBox<String> comboProfiles;
    private javax.swing.JButton jButton1;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JScrollPane jScrollPane1;
    private javax.swing.JScrollPane jScrollPane2;
    private javax.swing.JLabel lblInfo;
    private javax.swing.JLabel lblPozycje;
    private javax.swing.JPanel panelDrop;
    private javax.swing.JPanel panelDropPositions;
    private javax.swing.JProgressBar progressBar;
    private javax.swing.JTable tblDocuments;
    private javax.swing.JTable tblPositions;
    // End of variables declaration//GEN-END:variables
}
