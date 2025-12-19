
package com.magazyn.utils;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.util.*;

/**
 * Prosty manager ustawień użytkownika (JSON w katalogu domowym).
 * Przechowuje ostatnio używany profil, ścieżkę do mapowania, listę ostatnich plików,
 * tryb cichy (silentMode) oraz opcjonalne flagi auto-load/auto-apply.
 *
 * Plik: ~/.magazyn_importer/settings.json
 */
public class SettingsManager {

    private static final String SETTINGS_DIR =
            System.getProperty("user.home") + File.separator + ".magazyn_importer";
    private static final String SETTINGS_FILE = SETTINGS_DIR + File.separator + "settings.json";

    // --- I/O wewnętrzne ---

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readAll() {
        try {
            File f = new File(SETTINGS_FILE);
            if (!f.exists()) return new LinkedHashMap<>();
            ObjectMapper m = new ObjectMapper();
            Map<String, Object> raw = m.readValue(f, Map.class);
            return (raw == null) ? new LinkedHashMap<>() : raw;
        } catch (Exception ex) {
            ex.printStackTrace();
            return new LinkedHashMap<>();
        }
    }

    private static void writeAll(Map<String, Object> settings) {
        try {
            File dir = new File(SETTINGS_DIR);
            if (!dir.exists()) dir.mkdirs();
            ObjectMapper m = new ObjectMapper();
            m.writerWithDefaultPrettyPrinter().writeValue(new File(SETTINGS_FILE), settings);
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    // --- Ostatnio używany profil ---

    public static String getLastProfile() {
        Object v = readAll().get("lastProfile");
        return (v instanceof String) ? (String) v : null;
    }

    public static void setLastProfile(String profileName) {
        Map<String, Object> s = readAll();
        s.put("lastProfile", profileName);
        writeAll(s);
    }

    // --- Tryb cichy (silentMode) ---

    public static boolean isSilentModeEnabled() {
        Object v = readAll().get("silentMode");
        return (v instanceof Boolean) ? (Boolean) v : false; // domyślnie: wyłączony
    }

    public static void setSilentModeEnabled(boolean enabled) {
        Map<String, Object> s = readAll();
        s.put("silentMode", enabled);
        writeAll(s);
    }

    // --- Ostatnie mapowanie (ścieżka do pliku .json) ---

    public static String getLastMappingPath() {
        Object v = readAll().get("lastMappingPath");
        return (v instanceof String) ? (String) v : null;
    }

    public static void setLastMappingPath(String mappingPath) {
        Map<String, Object> s = readAll();
        s.put("lastMappingPath", mappingPath);
        writeAll(s);
    }

    // --- Ostatnie pliki danych (lista ścieżek) ---

    @SuppressWarnings("unchecked")
    public static List<String> getLastDataFiles() {
        Object v = readAll().get("lastDataFiles");
        if (v instanceof List) return (List<String>) v;
        return new ArrayList<>();
    }

    public static void setLastDataFiles(List<String> files) {
        Map<String, Object> s = readAll();
        s.put("lastDataFiles", (files == null) ? List.of() : files);
        writeAll(s);
    }

    // --- Flaga: auto-nakładanie mapowania po wczytaniu pliku ---

    public static boolean isAutoApplyMappingOnStartup() {
        Object v = readAll().get("autoApplyMappingOnStartup");
        return (v instanceof Boolean) ? (Boolean) v : true; // domyślnie: włączone
    }

    public static void setAutoApplyMappingOnStartup(boolean enabled) {
        Map<String, Object> s = readAll();
        s.put("autoApplyMappingOnStartup", enabled);
        writeAll(s);
    }

    // --- Flaga: auto-ładowanie profilu przy starcie ---

    public static boolean isAutoLoadProfileOnStartup() {
        Object v = readAll().get("autoLoadProfileOnStartup");
        return (v instanceof Boolean) ? (Boolean) v : true; // domyślnie: włączone
    }

    public static void setAutoLoadProfileOnStartup(boolean enabled) {
     Map<String, Object> s = readAll();
        s.put("autoLoadProfileOnStartup", enabled);
        writeAll(s);
    }
    
// === Globalne ustawienia DB ===//
public static String getLastSchema() {
    Object v = readAll().get("lastSchema");
    return (v instanceof String) ? (String) v : null;
}
public static void setLastSchema(String schema) {
    Map<String, Object> s = readAll();
    s.put("lastSchema", schema);
    writeAll(s);
}

public static String getLastPackage() {
    Object v = readAll().get("lastPackage");
    return (v instanceof String) ? (String) v : null;
}
public static void setLastPackage(String pkg) {
    Map<String, Object> s = readAll();
    s.put("lastPackage", pkg);
    writeAll(s);
}

public static boolean isUsePackage() {
    Object v = readAll().get("usePackage");
    return (v instanceof Boolean) ? (Boolean) v : true; // domyślnie: używamy pakietu
}
public static void setUsePackage(boolean use) {
    Map<String, Object> s = readAll();
    s.put("usePackage", use);
    writeAll(s);
}
}