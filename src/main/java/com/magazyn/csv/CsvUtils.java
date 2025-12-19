/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.magazyn.csv;

import com.magazyn.model.Document;
import com.magazyn.model.DocumentHeader;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JOptionPane;

public class CsvUtils {

    /**
     * Sprawdza czy plik zawiera linie zaczynające się od 'N' lub 'P' (ignoruje
     * wielkość liter). Zwraca: - "LABELED" jeśli przynajmniej jedna linia
     * zaczyna się od 'N' lub 'P' - "UNLABELED_HEADERS" jeśli pierwszy nie-pusty
     * wiersz zawiera 6 kolumn (nagłówek) - "POSITIONS_ONLY" jeśli w pliku są
     * linie odpowiadające strukturze pozycji (np. zaczynają się od numeru
     * dokumentu lub mają LP) - "UNKNOWN" w przeciwnym razie
     */
  /*    public static String detectFileType(String path) {
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line;
            int checked = 0;
            while ((line = br.readLine()) != null && checked < 50) {
                line = line.trim();
                if (line.isEmpty()) continue;
                checked++;

                // split by ; using -1 to preserve empty trailing fields
                String[] p = line.split(";", -1);

                // if first column is N or P -> labeled format
                String first = p[0].trim();
                if (first.equalsIgnoreCase("N") || first.equalsIgnoreCase("P")) {
                    return "LABELED";
                }

                // if line has at least 6 columns and second column looks like a date YYYY- or yyyy- or contains '-', treat as header-only
                if (p.length >= 6) {
                    // try to detect date in p[1] quickly
                    String maybeDate = p[1].trim();
                    if (maybeDate.matches("\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}") || maybeDate.matches("\\d{1,2}[-/]\\d{1,2}[-/]\\d{4}") || maybeDate.length()>=6) {
                        return "UNLABELED_HEADERS";
                    } else {
                        // but if p[0] is not N/P and there are many columns but no date, may be positions-only
                        if (p.length >= 5) {
                            // heurystyka: jeśli p[0] wygląda jak numer dokumentu (zawiera '/'), treat as positions-only or header-only depending on format
                            if (p[0].contains("/") || p[0].matches(".*\\d.*")) {
                                return "POSITIONS_ONLY";
                            }
                        }
                    }
                }

                // fallback: examine columns number
                if (p.length == 5 || p.length == 6) {
                    return "UNLABELED_HEADERS";
                }
            }
        } catch (Exception ex) {
            System.err.println("Błąd podczas wykrywania typu pliku: " + ex.getMessage());
        }
        return "UNKNOWN";
    }*/



public static String detectFileType(String path) {
    try (BufferedReader br = new BufferedReader(new FileReader(path))) {
        String firstLine = null;
        String secondLine = null;

        // Wczytaj pierwsze dwa niepuste wiersze
        while ((firstLine = br.readLine()) != null && firstLine.trim().isEmpty()) {}
        while ((secondLine = br.readLine()) != null && secondLine.trim().isEmpty()) {}

        if (firstLine == null) return askUserForFileType(); // brak danych → fallback

        String[] firstCols = firstLine.split(";", -1);

        // LABELED: pierwszy znak w kolumnie to N lub P
        if (firstCols.length > 0 && (firstCols[0].equalsIgnoreCase("N") || firstCols[0].equalsIgnoreCase("P"))) {
            return "LABELED";
        }

        // Jeśli pierwszy wiersz wygląda jak nagłówki (dużo kolumn, brak liczb)
        int textCount = 0;
        for (String col : firstCols) {
            if (!col.matches("\\d+") && !col.matches("\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}")) {
                textCount++;
            }
        }
        if (firstCols.length >= 6 && textCount >= firstCols.length - 1) {
            return "UNLABELED_HEADERS";
        }

        // Jeśli zawiera typowe pola pozycji
        String lowerFirst = firstLine.toLowerCase();
        if (lowerFirst.contains("indeks") || lowerFirst.contains("ilość")) {
            return "POSITIONS_ONLY";
        }

        // Fallback: jeśli ma dużo kolumn → nagłówki, inaczej pozycje
        if (firstCols.length >= 6) {
            return "UNLABELED_HEADERS";
        } else if (firstCols.length >= 3) {
            return "POSITIONS_ONLY";
        }

        // Jeśli nic nie pasuje → fallback z oknem wyboru
        return askUserForFileType();

    } catch (Exception ex) {
        System.err.println("Błąd podczas wykrywania typu pliku: " + ex.getMessage());
    }
    return askUserForFileType();
}

// Fallback: pytanie użytkownika o typ pliku
private static String askUserForFileType() {
    String[] options = {"LABELED", "UNLABELED_HEADERS", "POSITIONS_ONLY"};
    Object selected = JOptionPane.showInputDialog(
        null,
        "Nie udało się rozpoznać typu pliku. Wybierz typ:",
        "Wybór typu pliku",
        JOptionPane.QUESTION_MESSAGE,
        null,
        options,
        options[1]
    );
    return selected != null ? selected.toString() : "UNKNOWN";
}


    private List<Document> convertHeadersToDocuments(List<DocumentHeader> headers, String path) {
        List<Document> list = new ArrayList<>();
        if (headers == null) {
            return list;
        }
        for (DocumentHeader h : headers) {
            Document d = new Document();
            d.setDoImport(true);                    // Twoja metoda
            d.setTyp(h.type != null ? h.type : "");
            d.setData(h.date != null ? h.date : "");
            d.setNumerZlecenia(h.number != null ? h.number : "");
            d.setMagazyn(h.magazyn != null ? h.magazyn : "");
            d.setUwagi(h.uwagi != null ? h.uwagi : "");
            // jeśli Document ma pole itemCount lub liczbaPozycji
            int cnt = 0;
            if (h.pozycje != null) {
                cnt = h.pozycje.size();
            }
            d.setLiczbaPozycji(cnt);               // Twoja metoda
            d.setFileName(new File(path).getName());
            // ewentualnie: skopiuj pozycje z DocumentHeader do Document.positions jeśli Twoja Document trzyma listę pozycji
            // Jeżeli Twoja klasa Document ma listę pozycji (np. getPositions()), niech ona trzyma DocumentPosition lub Position — 
            // tutaj zostawiam bez kopiowania, bo w późniejszych etapach będziemy łączyć lists.
            list.add(d);
        }
        return list;
    }

}
