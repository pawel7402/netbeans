package com.magazyn.gui;

import com.fasterxml.jackson.databind.ObjectMapper;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MappingForm extends JDialog {

    private List<String> profileDocs;
    private List<String> profilePos;
    private List<String> fileDocCols;
    private List<String> filePosCols;

    private Map<String, JComboBox<String>> docCombos = new HashMap<>();
    private Map<String, JComboBox<String>> posCombos = new HashMap<>();

    private String profileName;

    // [CONFIRM-CLOSE] dodane: label z informacją o profilu i kolumnach
    private JLabel lblProfileInfo;

// [CONFIRM-CLOSE] flaga: czy zapis został potwierdzony w oknie (YES)
    private boolean saveConfirmed = false;

// [DIRTY FLAG] flaga: czy użytkownik zmienił jakiekolwiek przypisanie (mapowanie)
    private boolean dirty = false;

// [DIRTY FLAG] tłumienie akcji listenerów przy zmianach programowych
    private boolean suppressDirty = true;

    public boolean wasSaveConfirmed() {
        return saveConfirmed;
    }

    public MappingForm(Frame parent, String profileName, List<String> profileDocs, List<String> profilePos,
            List<String> fileDocCols, List<String> filePosCols) {
        super(parent, "Mapowanie kolumn - Profil: " + profileName, true); // modalne
        this.profileName = profileName;
        this.profileDocs = profileDocs;
        this.profilePos = profilePos;
        this.fileDocCols = fileDocCols;
        this.filePosCols = filePosCols;

        setSize(800, 600);
        // [CONFIRM-CLOSE] zmiana: kontrolujemy zamknięcie (pytanie o zapis)
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        initUI();

        // [CONFIRM-CLOSE] pytanie o zapis przy zamykaniu krzyżykiem
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                onCloseWithConfirm(); // wspólny handler
            }
        });
    }

    private void initUI() {
        setLayout(new BorderLayout());

        // [PROFILE LABEL] — informacje o profilu i liczbie kolumn pliku
        lblProfileInfo = new JLabel(buildProfileInfoText(), SwingConstants.CENTER);
        lblProfileInfo.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        add(lblProfileInfo, BorderLayout.NORTH);

        JPanel mainPanel = new JPanel(new GridLayout(1, 2, 20, 0));

        // Sekcja Dokumenty
        JPanel docPanel = createMappingPanel("Mapowanie kolumn dla dokumentów", profileDocs, fileDocCols, docCombos);

        // Sekcja Pozycje
        JPanel posPanel;
        if (filePosCols == null || filePosCols.isEmpty()) {
            posPanel = new JPanel(new BorderLayout());
            posPanel.add(new JLabel("Brak pliku pozycji – mapowanie tylko dla nagłówków", SwingConstants.CENTER), BorderLayout.CENTER);
        } else {
            posPanel = createMappingPanel("Mapowanie kolumn dla pozycji", profilePos, filePosCols, posCombos);
        }

        // ✅ Zawsze dodaj oba panele
        mainPanel.add(docPanel);
        mainPanel.add(posPanel);

        // Dolny panel
        JPanel bottomPanel = new JPanel(new FlowLayout(FlowLayout.CENTER));
        JButton btnSaveMapping = new JButton("Zapisz mapowanie");
        JButton btnLoadMapping = new JButton("Wczytaj mapowanie");
        JButton btnOk = new JButton("OK");

        btnSaveMapping.addActionListener(e -> saveMapping());
        btnLoadMapping.addActionListener(e -> loadMapping());
        // [CONFIRM-CLOSE] OK również pyta o zapis
        btnOk.addActionListener(e -> onCloseWithConfirm());

        bottomPanel.add(btnSaveMapping);
        bottomPanel.add(btnLoadMapping);
        bottomPanel.add(btnOk);

        add(mainPanel, BorderLayout.CENTER);
        add(bottomPanel, BorderLayout.SOUTH);

        suppressDirty = false;
        dirty = false;

    }

// [DIRTY LISTENER] rejestracja „brudnego” stanu przy zmianie wyboru w comboboxach
    /* private void attachDirtyListener(JComboBox<String> combo) {
        if (combo == null) {
            return;
        }
        combo.addActionListener(e -> {
            dirty = true; // każda zmiana w comboboxie oznacza „brudny” stan
        });
    } */
// [DIRTY LISTENER] zaznaczenie „brudnego” stanu tylko przy zmianie użytkownika
    private void attachDirtyListener(JComboBox<String> combo) {
        if (combo == null) {
            return;
        }
        combo.addActionListener(e -> {
            if (!suppressDirty) {  // <-- tłumimy zdarzenia podczas zmian programowych
                dirty = true;
            }
        });
    }

    // [PROFILE LABEL] budowa tekstu dla labela informacji o profilu
    private String buildProfileInfoText() {
        int docsCount = (fileDocCols != null) ? fileDocCols.size() : 0;
        int posCount = (filePosCols != null) ? filePosCols.size() : 0;
        return String.format("Wczytany profil: %s | Kolumny pliku → dokumenty: %d / pozycje: %d",
                profileName, docsCount, posCount);
    }

    private JPanel createMappingPanel(String title, List<String> profileCols, List<String> fileCols,
            Map<String, JComboBox<String>> comboMap) {
        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;

        JLabel lblHeader = new JLabel(title);
        lblHeader.setFont(lblHeader.getFont().deriveFont(Font.BOLD));
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        panel.add(lblHeader, gbc);

        gbc.gridwidth = 1;
        int row = 1;
        if (profileCols != null) {
            for (String col : profileCols) {
                gbc.gridx = 0;
                gbc.gridy = row;
                panel.add(new JLabel(col), gbc);

                gbc.gridx = 1;

                JComboBox<String> combo = new JComboBox<>();
                combo.addItem("BRAK"); // ✅ opcja BRAK
                if (fileCols != null) {
                    for (String fileCol : fileCols) {
                        combo.addItem(fileCol);
                    }
                }
                autoSelect(combo, col, fileCols);
                panel.add(combo, gbc);
                comboMap.put(col, combo);
// [DIRTY LISTENER] — znakujemy zmiany w comboboxach
                attachDirtyListener(combo);

                row++;
            }
        }
        return panel;
    }

    private void autoSelect(JComboBox<String> combo, String profileCol, List<String> fileCols) {
        if (fileCols == null) {
            return;
        }
        for (String col : fileCols) {
            if (col.equalsIgnoreCase(profileCol)) {
                combo.setSelectedItem(col);
                break;
            }
        }
    }

    private void setIfExists(JComboBox<String> combo, String value) {
        if (combo == null) {
            return;
        }

        if (value == null || "BRAK".equalsIgnoreCase(value)) {
            // świadomie ustaw „BRAK” gdy w mapowaniu było BRAK / null
            combo.setSelectedItem("BRAK");
            return;
        }

        for (int i = 0; i < combo.getItemCount(); i++) {
            String item = combo.getItemAt(i);
            if (item != null && item.equalsIgnoreCase(value)) {
                combo.setSelectedIndex(i);
                return;
            }
        }

        // jeśli kolumna nie istnieje w aktualnych nagłówkach,
        // NIE zmieniamy wyboru — pozostawiamy to, co ustawił autoSelect(...)
    }

    private void saveMapping() {
        try {
            Map<String, Object> mapping = new HashMap<>();
            mapping.put("profil", profileName);

            Map<String, String> mapDocs = new HashMap<>();
            if (profileDocs != null) {
                for (String col : profileDocs) {
                    JComboBox<String> combo = docCombos.get(col);
                    String sel = (combo != null) ? (String) combo.getSelectedItem() : "BRAK"; // [HEADERS-ONLY FIX]
                    mapDocs.put(col, sel);
                }
            }

            Map<String, String> mapPos = new HashMap<>();
            if (profilePos != null) {
                for (String col : profilePos) {
                    JComboBox<String> combo = posCombos.get(col);
                    String sel = (combo != null) ? (String) combo.getSelectedItem() : "BRAK"; // [HEADERS-ONLY FIX]
                    mapPos.put(col, sel);
                }
            }

            mapping.put("mapowanieDokumenty", mapDocs);
            mapping.put("mapowaniePozycje", mapPos);

            File dir = new File(System.getProperty("user.home") + File.separator + ".magazyn_importer" + File.separator + "mapowania");
            if (!dir.exists()) {
                dir.mkdirs();
            }

            File file = new File(dir, profileName + "_mapping.json");
            ObjectMapper mapper = new ObjectMapper();
            mapper.writerWithDefaultPrettyPrinter().writeValue(file, mapping);

            JOptionPane.showMessageDialog(this, "Mapowanie zapisane!");
            dirty = false; // po zapisie traktujemy stan jako „czysty” (opcjonalnie)
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd zapisu mapowania: " + ex.getMessage());
        }
        dirty = false;
    }

/**
 * Wczytuje mapowanie z pliku {user.home}/.magazyn_importer/mapowania/<profil>_mapping.json
 * i ustawia zaznaczenia w comboboxach.
 * [SUPPRESS] Wczytanie zapisanych wartości NIE powinno oznaczać okna jako „brudne”.
 */
@SuppressWarnings("unchecked")
private void loadMapping() {
    try {
        File file = new File(System.getProperty("user.home")
                + File.separator + ".magazyn_importer"
                + File.separator + "mapowania"
                + File.separator + profileName + "_mapping.json");

        if (!file.exists()) {
            JOptionPane.showMessageDialog(this, "Brak zapisanego mapowania dla profilu: " + profileName);
            return;
        }

        ObjectMapper mapper = new ObjectMapper();
        Map<String, Object> mapping = mapper.readValue(file, Map.class);

        Map<String, String> mapDocs = (Map<String, String>) mapping.get("mapowanieDokumenty");
        Map<String, String> mapPos  = (Map<String, String>) mapping.get("mapowaniePozycje");

        // [SUPPRESS START] – ładowanie zapisanych wartości nie ma „brudzić”
        boolean old = suppressDirty;
        suppressDirty = true;
        try {
            if (mapDocs != null && profileDocs != null) {
                for (String col : profileDocs) {
                    if (mapDocs.containsKey(col)) {
                        setIfExists(docCombos.get(col), mapDocs.get(col));
                    }
                }
            }

            if (mapPos != null && profilePos != null) {
                for (String col : profilePos) {
                    if (mapPos.containsKey(col)) {
                        setIfExists(posCombos.get(col), mapPos.get(col));
                    }
                }
            }
        } finally {
            suppressDirty = old;
        }
        // [SUPPRESS END]
        dirty = false; // po wczytaniu traktujemy jako „czysty” stan

        JOptionPane.showMessageDialog(this, "Mapowanie wczytane!");
    } catch (Exception ex) {
        JOptionPane.showMessageDialog(this, "Błąd wczytania mapowania: " + ex.getMessage());
    }
}
/*    private void loadMapping() {
        try {
            File file = new File(System.getProperty("user.home") + File.separator + ".magazyn_importer" + File.separator + "mapowania" + File.separator + profileName + "_mapping.json");
            if (!file.exists()) {
                JOptionPane.showMessageDialog(this, "Brak zapisanego mapowania dla profilu: " + profileName);
                return;
            }

            ObjectMapper mapper = new ObjectMapper();
            Map<String, Object> mapping = mapper.readValue(file, Map.class);

            Map<String, String> mapDocs = (Map<String, String>) mapping.get("mapowanieDokumenty");
            Map<String, String> mapPos = (Map<String, String>) mapping.get("mapowaniePozycje");

            if (mapDocs != null && profileDocs != null) {
                for (String col : profileDocs) {
                    if (mapDocs.containsKey(col)) {
                        setIfExists(docCombos.get(col), mapDocs.get(col));
                    }
                }
            }

            if (mapPos != null && profilePos != null) {
                for (String col : profilePos) {
                    if (mapPos.containsKey(col)) {
                        setIfExists(posCombos.get(col), mapPos.get(col));
                    }
                }
            }

            JOptionPane.showMessageDialog(this, "Mapowanie wczytane!");
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Błąd wczytania mapowania: " + ex.getMessage());
        }
        dirty = false; // wczytanie mappingu = stan „czysty” (opcjonalnie)
    }
*/
    /**
     * Wstępne nałożenie mapowania (np. z MainForm) PRZED pokazaniem okna. Używa
     * bezpiecznego setIfExists(...) — nie nadpisze automatycznego dopasowania,
     * jeśli wskazana kolumna nie istnieje w bieżących nagłówkach.
     */
 /*   public void preloadMapping(Map<String, Map<String, String>> initial) {
        if (initial == null) {
            return;
        }

        Map<String, String> mapDocs = initial.get("dokumenty");
        Map<String, String> mapPos = initial.get("pozycje");

        if (mapDocs != null && profileDocs != null) {
            for (String col : profileDocs) {
                String val = mapDocs.get(col);
                setIfExists(docCombos.get(col), val);
            }
        }
        if (mapPos != null && profilePos != null) {
            for (String col : profilePos) {
                String val = mapPos.get(col);
                setIfExists(posCombos.get(col), val); // [HEADERS-ONLY FIX] posCombos.get(col) może być null → setIfExists to obsługuje
            }
        }
    }
*/
    
/**
 * Wstępne nałożenie mapowania (np. z MainForm) PRZED pokazaniem okna.
 * Używa bezpiecznego setIfExists(...) — nie nadpisze automatycznego dopasowania,
 * jeśli wskazana kolumna nie istnieje w bieżących nagłówkach.
 * [SUPPRESS] Zmiany programowe NIE powinny oznaczać okna jako „brudne”.
 */
public void preloadMapping(Map<String, Map<String, String>> initial) {
    if (initial == null) return;

    // [SUPPRESS START] – zmiany programowe, nie mają brudzić
    boolean old = suppressDirty;
    suppressDirty = true;
    try {
        Map<String, String> mapDocs = initial.get("dokumenty");
        Map<String, String> mapPos  = initial.get("pozycje");

        if (mapDocs != null && profileDocs != null) {
            for (String col : profileDocs) {
                String val = mapDocs.get(col);
                // bezpiecznie: docCombos.get(col) może być null, setIfExists to obsłuży
                setIfExists(docCombos.get(col), val);
            }
        }
        if (mapPos != null && profilePos != null) {
            for (String col : profilePos) {
                String val = mapPos.get(col);
                // [HEADERS-ONLY FIX] posCombos.get(col) może być null przy mapowaniu tylko nagłówków
                setIfExists(posCombos.get(col), val);
            }
        }
    } finally {
        suppressDirty = old;
    }
    // [SUPPRESS END] – preload nie czyni okna brudnym
    dirty = false;
}

    public Map<String, Map<String, String>> getMapping() {
        Map<String, Map<String, String>> result = new HashMap<>();
        Map<String, String> docsMap = new HashMap<>();
        if (profileDocs != null) {
            for (String col : profileDocs) {
                JComboBox<String> combo = docCombos.get(col);
                String sel = (combo != null) ? (String) combo.getSelectedItem() : "BRAK"; // [HEADERS-ONLY FIX]
                docsMap.put(col, sel);
            }
        }

        Map<String, String> posMap = new HashMap<>();
        if (profilePos != null) {
            for (String col : profilePos) {
                JComboBox<String> combo = posCombos.get(col);
                String sel = (combo != null) ? (String) combo.getSelectedItem() : "BRAK"; // [HEADERS-ONLY FIX]
                posMap.put(col, sel);
            }
        }
        result.put("dokumenty", docsMap);
        result.put("pozycje", posMap);
        return result;
    }

    // [CONFIRM-CLOSE] wspólny handler pytający o zapis przy zamykaniu
    /*  private void onCloseWithConfirm() {
        int choice = JOptionPane.showConfirmDialog(
                this,
                "Zapisać mapowanie dla profilu '" + profileName + "'?\n\n"
                + "Tak – zapisze i zamknie okno.\n"
                + "Nie – zamknie okno bez zapisu.\n"
                + "Anuluj – pozostanie w oknie.",
                "Zapisać mapowanie?",
                JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE
        );

        if (choice == JOptionPane.CANCEL_OPTION) {
            return; // pozostajemy w oknie
        }
        if (choice == JOptionPane.YES_OPTION) {
            // zapis i zamknięcie
            saveConfirmed = true;
            saveMapping();
            dispose();
        } else {
            // NO → bez zapisu, tylko zamknięcie
            saveConfirmed = false;
            dispose();
        }
    } */
// [CONFIRM-CLOSE COSMETIC] wspólny handler pytający o zapis przy zamykaniu
    private void onCloseWithConfirm() {
        if (!dirty) {
            // Nic nie zmieniono — prosty prompt o zamknięcie, bez pytania o zapis
            int choice = JOptionPane.showConfirmDialog(
                    this,
                    "Nie wprowadzono zmian.\nZamknąć okno?",
                    "Zamknąć bez zmian?",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.QUESTION_MESSAGE
            );
            if (choice == JOptionPane.YES_OPTION) {
                saveConfirmed = false; // nie zapisujemy
                dispose();
            } else {
                // NO -> pozostajemy w oknie
            }
            return;
        }

        // Są zmiany — pytamy o zapis
        int choice = JOptionPane.showConfirmDialog(
                this,
                "Zapisać mapowanie dla profilu '" + profileName + "'?\n\n"
                + "Tak – zapisze i zamknie okno.\n"
                + "Nie – zamknie okno bez zapisu.\n"
                + "Anuluj – pozostanie w oknie.",
                "Zapisać mapowanie?",
                JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE
        );

        if (choice == JOptionPane.CANCEL_OPTION) {
            return; // pozostajemy w oknie
        }
        if (choice == JOptionPane.YES_OPTION) {
            saveConfirmed = true;
            saveMapping();  // zapis pliku
            dispose();
        } else {
            // NO → bez zapisu, tylko zamknięcie
            saveConfirmed = false;
            dispose();
        }

    }

}
