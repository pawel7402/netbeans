package com.magazyn.csv;

import com.magazyn.model.DocumentHeader;
import com.magazyn.model.DocumentPosition;
import com.magazyn.model.Document;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.*;

public class CsvParser {

    // -------------------- STARE METODY (zostają) --------------------
    public static List<DocumentHeader> parseLabeled(String path) throws Exception {
        List<DocumentHeader> documents = new ArrayList<>();
        DocumentHeader currentDoc = null;

        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }

                String[] p = line.split(";", -1);
                String rowType = p[0].trim(); // N or P

                if ("N".equalsIgnoreCase(rowType)) {
                    if (p.length < 6) {
                        throw new Exception("Nieprawidłowy format nagłówka (za mało kolumn).");
                    }

                    currentDoc = new DocumentHeader();
                    currentDoc.type = p[1].trim();
                    currentDoc.date = p[2].trim();
                    currentDoc.number = p[3].trim();
                    currentDoc.magazyn = p[4].trim();
                    currentDoc.uwagi = p[5].trim();
                    documents.add(currentDoc);

                } else if ("P".equalsIgnoreCase(rowType)) {
                    if (p.length < 11) {
                        throw new Exception("Nieprawidłowy format wiersza pozycji (za mało kolumn).");
                    }
                    if (currentDoc == null) {
                        throw new Exception("Pozycja bez nagłówka (P bez N).");
                    }

                    DocumentPosition pos = new DocumentPosition();
                    try {
                        pos.lp = Integer.parseInt(p[6].trim());
                    } catch (NumberFormatException ex) {
                        pos.lp = 0;
                    }
                    pos.indeks = p[7].trim();
                    pos.nazwa = p[8].trim();
                    try {
                        pos.ilosc = Double.parseDouble(p[9].trim());
                    } catch (NumberFormatException ex) {
                        pos.ilosc = 0.0;
                    }
                    pos.jm = p[10].trim();

                    currentDoc.pozycje.add(pos);
                }
            }
        }
        return documents;
    }

    public static List<Document> parseUnlabeledHeaders(String path) throws Exception {
        List<Document> docs = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                String[] p = line.split(";", -1);
                if (p.length < 5) {
                    continue;
                }

                Document d = new Document();
                d.setDoImport(true);
                d.setTyp(p[0].trim());
                d.setData(p[1].trim());
                d.setNumerZlecenia(p[2].trim());
                d.setMagazyn(p[3].trim());
                d.setUwagi(p[4].trim());

                if (p.length >= 6 && !p[5].trim().isEmpty()) {
                    try {
                        d.setLiczbaPozycji(Integer.parseInt(p[5].trim()));
                    } catch (Exception ex) {
                        d.setLiczbaPozycji(0);
                    }
                } else {
                    d.setLiczbaPozycji(0);
                }
                docs.add(d);
            }
        }
        return docs;
    }

    public static List<DocumentItemWithDocId> parsePositionsOnly(String path) throws Exception {
        List<DocumentItemWithDocId> result = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                String[] p = line.split(";", -1);
                if (p.length < 6) {
                    continue;
                }

                DocumentItemWithDocId it = new DocumentItemWithDocId();
                it.documentNumber = p[0].trim();
                try {
                    it.lp = Integer.parseInt(p[1].trim());
                } catch (NumberFormatException ex) {
                    it.lp = 0;
                }
                it.sku = p[2].trim();
                it.name = p[3].trim();
                try {
                    it.qty = Double.parseDouble(p[4].trim());
                } catch (Exception ex) {
                    it.qty = 0.0;
                }
                it.unit = p[5].trim();
                result.add(it);
            }
        }
        return result;
    }

    // -------------------- NOWE METODY (dynamiczne) --------------------
    public static List<DocumentHeader> parseLabeledDynamic(String path) throws Exception {
        List<DocumentHeader> documents = new ArrayList<>();
        DocumentHeader currentDoc = null;

        Map<String, Integer> docColumns = null;
        Map<String, Integer> posColumns = null;

        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }

                String[] p = line.split(";", -1);
                String rowType = p[0].trim();

                if ("N".equalsIgnoreCase(rowType) && docColumns == null) {
                    docColumns = buildColumnMap(p);
                    continue;
                }
                if ("P".equalsIgnoreCase(rowType) && posColumns == null) {
                    posColumns = buildColumnMap(p);
                    continue;
                }

                if ("N".equalsIgnoreCase(rowType)) {
                    currentDoc = new DocumentHeader();
                    currentDoc.type = getSafe(p, docColumns, "Typ");
                    currentDoc.date = getSafe(p, docColumns, "Data");
                    currentDoc.number = getSafe(p, docColumns, "Numer");
                    currentDoc.magazyn = getSafe(p, docColumns, "Magazyn");
                    currentDoc.uwagi = getSafe(p, docColumns, "Uwagi");
                    documents.add(currentDoc);
                } else if ("P".equalsIgnoreCase(rowType)) {
                    if (currentDoc == null) {
                        throw new Exception("Pozycja bez nagłówka (P bez N).");
                    }

                    DocumentPosition pos = new DocumentPosition();
                    pos.lp = parseIntSafe(getSafe(p, posColumns, "LP"));
                    pos.indeks = getSafe(p, posColumns, "Indeks");
                    pos.nazwa = getSafe(p, posColumns, "Nazwa");
                    pos.ilosc = parseDoubleSafe(getSafe(p, posColumns, "Ilość"));
                    pos.jm = getSafe(p, posColumns, "JM");

                    currentDoc.pozycje.add(pos);
                }
            }
        }
        return documents;
    }

    public static List<Document> parseHeadersDynamic(String path) throws Exception {
        List<Document> docs = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String headerLine = br.readLine();
            if (headerLine == null) {
                throw new Exception("Plik jest pusty.");
            }

            String[] headers = headerLine.split(";", -1);
            Map<String, Integer> columnIndex = new HashMap<>();
            for (int i = 0; i < headers.length; i++) {
                columnIndex.put(headers[i].trim(), i);
            }

            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                String[] p = line.split(";", -1);

                Document d = new Document();
                d.setDoImport(true);
                d.setTyp(getSafe(p, columnIndex, "Typ"));
                d.setData(getSafe(p, columnIndex, "Data"));
                d.setNumerZlecenia(getSafe(p, columnIndex, "Numer"));
                d.setMagazyn(getSafe(p, columnIndex, "Magazyn"));
                d.setUwagi(getSafe(p, columnIndex, "Uwagi"));

                String liczbaPozycji = getSafe(p, columnIndex, "LiczbaPozycji");
                d.setLiczbaPozycji(liczbaPozycji.isEmpty() ? 0 : parseIntSafe(liczbaPozycji));

                docs.add(d);
            }
        }
        return docs;
    }

    public static List<DocumentItemWithDocId> parsePositionsDynamic(String path) throws Exception {
        List<DocumentItemWithDocId> result = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String headerLine = br.readLine();
            if (headerLine == null) {
                throw new Exception("Plik jest pusty.");
            }

            String[] headers = headerLine.split(";", -1);
            Map<String, Integer> columnIndex = new HashMap<>();
            for (int i = 0; i < headers.length; i++) {
                columnIndex.put(headers[i].trim(), i);
            }

            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                String[] p = line.split(";", -1);

                DocumentItemWithDocId item = new DocumentItemWithDocId();
                item.documentNumber = getSafe(p, columnIndex, "DocumentNumber");
                item.lp = parseIntSafe(getSafe(p, columnIndex, "LP"));
                item.sku = getSafe(p, columnIndex, "Indeks");
                item.name = getSafe(p, columnIndex, "Nazwa");
                item.qty = parseDoubleSafe(getSafe(p, columnIndex, "Ilość"));
                item.unit = getSafe(p, columnIndex, "JM");

                result.add(item);
            }
        }
        return result;
    }

    // -------------------- Helper methods --------------------
    private static Map<String, Integer> buildColumnMap(String[] headerRow) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 1; i < headerRow.length; i++) {
            map.put(headerRow[i].trim(), i);
        }
        return map;
    }

    private static String getSafe(String[] arr, Map<String, Integer> map, String key) {
        if (map == null || !map.containsKey(key)) {
            return "";
        }
        int idx = map.get(key);
        return (idx < arr.length) ? arr[idx].trim() : "";
    }

    private static int parseIntSafe(String val) {
        try {
            return Integer.parseInt(val);
        } catch (Exception e) {
            return 0;
        }
    }

    private static double parseDoubleSafe(String val) {
        try {
            return Double.parseDouble(val);
        } catch (Exception e) {
            return 0.0;
        }
    }

    public static List<String> getHeadersForDocuments(String path) throws Exception {
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                String[] p = line.split(";", -1);
                if ("N".equalsIgnoreCase(p[0].trim())) {
                    // Pierwszy wiersz N = nagłówki dokumentów
                    List<String> headers = new ArrayList<>();
                    for (int i = 1; i < p.length; i++) {
                        headers.add(p[i].trim());
                    }
                    return headers;
                }
            }
        }
        return new ArrayList<>();
    }

   /* public static List<String> getHeadersForPositions(String path) throws Exception {
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                String[] p = line.split(";", -1);
                if ("P".equalsIgnoreCase(p[0].trim())) {
                    // Pierwszy wiersz P = nagłówki pozycji
                    List<String> headers = new ArrayList<>();
                    for (int i = 1; i < p.length; i++) {
                        headers.add(p[i].trim());
                    }
                    return headers;
                }
            }
        }
        return new ArrayList<>();
    }
*/
    
public static List<String> getHeadersForPositions(String path) throws Exception {
    try (BufferedReader br = new BufferedReader(new FileReader(path))) {
        String line;
        while ((line = br.readLine()) != null) {
            if (line.trim().isEmpty()) continue;
            String[] p = line.split(";", -1);
            if ("P".equalsIgnoreCase(p[0].trim())) {
                List<String> headers = new ArrayList<>();
                for (int i = 1; i < p.length; i++) {
                    headers.add(p[i].trim());
                }
                return headers;
            }
        }
    }
    return new ArrayList<>();
}

    public static List<String> getHeaders(String path) throws Exception {
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String headerLine = br.readLine();
            if (headerLine == null) {
                throw new Exception("Plik jest pusty.");
            }
            String[] headers = headerLine.split(";", -1);
            return Arrays.asList(headers);
        }
    }

/*public static Map<String, List<Map<String, String>>> parseLabeledWithGrouping(String path) throws Exception {
    Map<String, List<Map<String, String>>> groupedPositions = new LinkedHashMap<>();
    String currentDocNum = null;
    List<String> posHeaders = null;

    try (BufferedReader br = new BufferedReader(new FileReader(path))) {
        String line;
        while ((line = br.readLine()) != null) {
            if (line.trim().isEmpty()) continue;
            String[] parts = line.split(";", -1);
            String type = parts[0].trim();

            if ("N".equalsIgnoreCase(type)) {
                currentDocNum = parts[3].trim(); // Numer dokumentu z nagłówka
                groupedPositions.putIfAbsent(currentDocNum, new ArrayList<>());
            } else if ("P".equalsIgnoreCase(type)) {
                if (posHeaders == null) {
                    // Pierwszy wiersz P = nagłówki pozycji
                    posHeaders = new ArrayList<>();
                    for (int i = 1; i < parts.length; i++) posHeaders.add(parts[i].trim());
                    continue;
                }
                if (currentDocNum != null) {
                    Map<String, String> posMap = new HashMap<>();
                    posMap.put("NumerDokumentu", currentDocNum); // ✅ Dodaj numer dokumentu
                    for (int i = 1; i < parts.length; i++) {
                        String colName = posHeaders.get(i - 1);
                        posMap.put(colName, parts[i].trim());
                    }
                    groupedPositions.get(currentDocNum).add(posMap);
                }
            }
        }
    }
    return groupedPositions;
}*/



public static Map<String, List<Map<String, String>>> parseLabeledWithGrouping(String path) throws Exception {
    Map<String, List<Map<String, String>>> groupedPositions = new LinkedHashMap<>();
    String currentDocId = null;
    List<String> posHeaders = null;
    int docIndex = 1;

    try (BufferedReader br = new BufferedReader(new FileReader(path))) {
        String line;
        while ((line = br.readLine()) != null) {
            if (line.trim().isEmpty()) continue;
            String[] parts = line.split(";", -1);
            String type = parts[0].trim();

            if ("N".equalsIgnoreCase(type)) {
                currentDocId = "DOC_" + docIndex++;
                groupedPositions.putIfAbsent(currentDocId, new ArrayList<>());
            } else if ("P".equalsIgnoreCase(type)) {
                if (posHeaders == null) {
                    posHeaders = new ArrayList<>();
                    for (int i = 1; i < parts.length; i++) posHeaders.add(parts[i].trim());
                    continue;
                }
                if (currentDocId != null) {
                    Map<String, String> posMap = new HashMap<>();
                    posMap.put("DocId", currentDocId); // ✅ Dodaj DocId
                    for (int i = 1; i < parts.length; i++) {
                        String colName = posHeaders.get(i - 1);
                        posMap.put(colName, parts[i].trim());
                    }
                    groupedPositions.get(currentDocId).add(posMap);
                }
            }
        }
    }
    return groupedPositions;
}

public static Map<String, Object> parseLabeledWithDocsAndPositions(String path) throws Exception {
    Map<String, List<Map<String, String>>> groupedPositions = new LinkedHashMap<>();
    List<Map<String, String>> documents = new ArrayList<>();
    List<String> docHeaders = null;
    List<String> posHeaders = null;
    String currentDocId = null;
    int docIndex = 1;

    try (BufferedReader br = new BufferedReader(new FileReader(path))) {
        String line;
        while ((line = br.readLine()) != null) {
            if (line.trim().isEmpty()) continue;
            String[] parts = line.split(";", -1);
            String type = parts[0].trim();

            if ("N".equalsIgnoreCase(type)) {
                if (docHeaders == null) {
                    docHeaders = new ArrayList<>();
                    for (int i = 1; i < parts.length; i++) docHeaders.add(parts[i].trim());
                    continue;
                }
                currentDocId = "DOC_" + docIndex++;
                Map<String, String> docMap = new HashMap<>();
                for (int i = 1; i < parts.length; i++) {
                    String colName = docHeaders.get(i - 1);
                    docMap.put(colName, parts[i].trim());
                }
                docMap.put("DocId", currentDocId);
                documents.add(docMap);
                groupedPositions.putIfAbsent(currentDocId, new ArrayList<>());
            } else if ("P".equalsIgnoreCase(type)) {
                if (posHeaders == null) {
                    posHeaders = new ArrayList<>();
                    for (int i = 1; i < parts.length; i++) posHeaders.add(parts[i].trim());
                    continue;
                }
                if (currentDocId != null) {
                    Map<String, String> posMap = new HashMap<>();
                    posMap.put("DocId", currentDocId);
                    for (int i = 1; i < parts.length; i++) {
                        String colName = posHeaders.get(i - 1);
                        posMap.put(colName, parts[i].trim());
                    }
                    groupedPositions.get(currentDocId).add(posMap);
                }
            }
        }
    }

    Map<String, Object> result = new HashMap<>();
    result.put("documents", documents);
    result.put("positions", groupedPositions);
    return result;
}



// Parsuje dowolny plik CSV do listy map (nagłówek -> wartość)
    public static List<Map<String, String>> parseDynamic(String path) throws Exception {
        List<Map<String, String>> result = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String headerLine = br.readLine();
            if (headerLine == null) {
                throw new Exception("Plik jest pusty.");
            }

            String[] headers = headerLine.split(";", -1);
            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                String[] values = line.split(";", -1);
                Map<String, String> rowMap = new HashMap<>();
                for (int i = 0; i < headers.length; i++) {
                    rowMap.put(headers[i].trim(), i < values.length ? values[i].trim() : "");
                }
                result.add(rowMap);
            }
        }
        return result;
    }

// Parsuje sekcję LABELED (N lub P) do listy map
    public static List<Map<String, String>> parseDynamicSection(String path, String sectionType) throws Exception {
        List<Map<String, String>> result = new ArrayList<>();
        List<String> headers = null;

        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                String[] parts = line.split(";", -1);
                String rowType = parts[0].trim();

                if (rowType.equalsIgnoreCase(sectionType) && headers == null) {
                    headers = new ArrayList<>();
                    for (int i = 1; i < parts.length; i++) {
                        headers.add(parts[i].trim());
                    }
                    continue;
                }

                if (rowType.equalsIgnoreCase(sectionType) && headers != null) {
                    Map<String, String> rowMap = new HashMap<>();
                    for (int i = 1; i < parts.length; i++) {
                        String colName = headers.get(i - 1);
                        rowMap.put(colName, parts[i].trim());
                    }
                    result.add(rowMap);
                }
            }
        }
        return result;
    }

    // Klasa pomocnicza
    public static class DocumentItemWithDocId {

        public String documentNumber;
        public int lp;
        public String sku;
        public String name;
        public double qty;
        public String unit;
    }
}
