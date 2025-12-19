
package com.magazyn.utils;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.util.*;

/**
 * Zarządzanie profilami (zapis/odczyt JSON) dla importera.
 * Obsługuje:
 *  - listy kolumn (dokumenty/pozycje),
 *  - mapowania parametrów procedur/funkcji,
 *  - nazwy wybranych funkcji (nagłówek/pozycje),
 *  - NAZWY TABEL docelowych oraz KOLUMNY WIĄŻĄCE (top-level w JSON),
 *  - PARAMETR LINKUJĄCY dla pozycji (paramIdDokPozycje),
 *  - listę profili (pliki .json w katalogu użytkownika).
 *
 * Fallback (bez zmiany sygnatury):
 *  - jeśli UI dopina specjalne klucze do map parametrów:
 *      "__FUNCTION__", "__TABLE_HDR__", "__TABLE_POS__", "__LINK_HDR__", "__LINK_POS__", "__PARAM_ID_DOK__"
 *    to saveProfile(...) wyciąga je i zapisuje jako osobne klucze top-level w JSON.
 */
public class JsonProfileManager {

    private static final String PROFILE_DIR =
            System.getProperty("user.home") + File.separator + ".magazyn_importer" + File.separator + "profiles";

    /**
     * Zapisuje profil z wymaganymi kolumnami i mapowaniem parametrów procedury/funkcji.
     *
     * Specjalne klucze w mapach (fallback, bez zmiany sygnatury):
     *  - "__FUNCTION__"        -> zapis do "funkcjaNaglowek"/"funkcjaPozycje"
     *  - "__TABLE_HDR__"       -> zapis do "tabelaNaglowek" (UPPERCASE)
     *  - "__TABLE_POS__"       -> zapis do "tabelaPozycje"  (UPPERCASE; może być "BRAK")
     *  - "__LINK_HDR__"        -> zapis do "kolumnaWiazacaNaglowek"
     *  - "__LINK_POS__"        -> zapis do "kolumnaWiazacaPozycje"
     *  - "__PARAM_ID_DOK__"    -> zapis do "paramIdDokPozycje"
     */
    public static void saveProfile(String profileName,
                                   List<String> dokumenty,
                                   List<String> pozycje,
                                   Map<String, String> paramNaglowek,
                                   Map<String, String> paramPozycje) throws Exception {
        File dir = new File(PROFILE_DIR);
        if (!dir.exists()) {
            dir.mkdirs();
        }

        // Kopie map, żeby nie modyfikować obiektów przekazanych przez wywołującego
        Map<String, String> headerMapToSave    = (paramNaglowek == null) ? new LinkedHashMap<>() : new LinkedHashMap<>(paramNaglowek);
        Map<String, String> positionsMapToSave = (paramPozycje  == null) ? new LinkedHashMap<>() : new LinkedHashMap<>(paramPozycje);

        // --- Funkcje (fallback: "__FUNCTION__" z map)
        String headerFunction    = headerMapToSave.remove("__FUNCTION__");
        String positionsFunction = positionsMapToSave.remove("__FUNCTION__");

        // --- Tabele i kolumny wiążące (fallback: z map parametrów)
        String headerTable         = headerMapToSave.remove("__TABLE_HDR__");       // np. DOKUMENTY
        String positionsTable      = positionsMapToSave.remove("__TABLE_POS__");    // np. POZYCJE_DOKUMENTOW lub BRAK
        String headerLinkColumn    = headerMapToSave.remove("__LINK_HDR__");        // np. ID_DOK
        String positionsLinkColumn = positionsMapToSave.remove("__LINK_POS__");     // np. ID_DOK

        // --- Parametr linkujący (pozycje) -> ID nagłówka (fallback: z mapy)
        String positionsIdParam    = positionsMapToSave.remove("__PARAM_ID_DOK__"); // np. IN_ID_DOK / HEADER_ID

        // Budowa danych profilu (top-level)
        Map<String, Object> profileData = new HashMap<>();
        profileData.put("profil", profileName);
        profileData.put("dokumenty", (dokumenty == null) ? List.of() : dokumenty);
        profileData.put("pozycje",   (pozycje   == null) ? List.of() : pozycje);
        profileData.put("parametryNaglowek", headerMapToSave);
        profileData.put("parametryPozycje", positionsMapToSave);

        // Zapis funkcji (jeśli przekazane)
        if (headerFunction != null && !headerFunction.isBlank()) {
            profileData.put("funkcjaNaglowek", headerFunction);
        }
        if (positionsFunction != null && !positionsFunction.isBlank()) {
            profileData.put("funkcjaPozycje", positionsFunction);
        }

        // Zapis tabel (top-level)
        if (headerTable != null && !headerTable.isBlank()) {
            profileData.put("tabelaNaglowek", headerTable.trim().toUpperCase(Locale.ROOT));
        }
        if (positionsTable != null && !positionsTable.isBlank()) {
            profileData.put("tabelaPozycje", positionsTable.trim().toUpperCase(Locale.ROOT));
        }

        // Zapis kolumn wiążących (top-level)
        if (headerLinkColumn != null && !headerLinkColumn.isBlank()) {
            profileData.put("kolumnaWiazacaNaglowek", headerLinkColumn);
        }
        if (positionsLinkColumn != null && !positionsLinkColumn.isBlank()) {
            profileData.put("kolumnaWiazacaPozycje", positionsLinkColumn);
        }

        // Zapis parametru linkującego (pozycje) -> ID nagłówka (top-level)
        if (positionsIdParam != null && !positionsIdParam.isBlank()) {
            profileData.put("paramIdDokPozycje", positionsIdParam);
        }

        ObjectMapper mapper = new ObjectMapper();
        mapper.writerWithDefaultPrettyPrinter()
              .writeValue(new File(dir, profileName + ".json"), profileData);
    }

    /**
     * Usuwa profil.
     */
    public static void deleteProfile(String profileName) throws Exception {
        File dir = new File(PROFILE_DIR);
        File file = new File(dir, profileName + ".json");
        if (file.exists()) {
            if (!file.delete()) {
                throw new Exception("Nie udało się usunąć pliku profilu: " + file.getAbsolutePath());
            }
        } else {
            throw new Exception("Profil nie istnieje: " + profileName);
        }
    }

public static void copyProfile(String sourceProfileName, String targetProfileName) throws Exception {
    if (sourceProfileName == null || sourceProfileName.isBlank())
        throw new IllegalArgumentException("Nazwa źródłowego profilu jest pusta.");
    if (targetProfileName == null || targetProfileName.isBlank())
        throw new IllegalArgumentException("Podaj nazwę nowego profilu.");

    File dir = new File(PROFILE_DIR);
    if (!dir.exists()) dir.mkdirs();

    File src = new File(dir, sourceProfileName + ".json");
    if (!src.exists()) {
        throw new Exception("Profil źródłowy nie istnieje: " + sourceProfileName);
    }

    File dst = new File(dir, targetProfileName + ".json");
    if (dst.exists()) {
        throw new Exception("Profil docelowy już istnieje: " + targetProfileName);
    }

    // Wczytaj JSON, podmień nazwę profilu, zapisz pod nową nazwą
    ObjectMapper mapper = new ObjectMapper();
    Map<String, Object> data = mapper.readValue(src, Map.class);

    // zaktualizuj klucz "profil"
    data.put("profil", targetProfileName);

       mapper.writerWithDefaultPrettyPrinter().writeValue(dst, data);
}
    /**
     * Wczytuje profil z pliku JSON.
     * Zwracana mapa zawiera m.in. klucze:
     *  - "profil"
     *  - "dokumenty" (List<String>)
     *  - "pozycje" (List<String>)
     *  - "parametryNaglowek" (Map<String,String>)
     *  - "parametryPozycje" (Map<String,String>)
     *  - "funkcjaNaglowek" (String) [opcjonalnie]
     *  - "funkcjaPozycje" (String) [opcjonalnie]
     *  - "tabelaNaglowek" (String) [opcjonalnie]
     *  - "tabelaPozycje" (String) [opcjonalnie]
     *  - "kolumnaWiazacaNaglowek" (String) [opcjonalnie]
     *  - "kolumnaWiazacaPozycje" (String) [opcjonalnie]
     *  - "paramIdDokPozycje" (String) [opcjonalnie]
     */
    public static Map<String, Object> loadProfile(String profileName) throws Exception {
        File file = new File(PROFILE_DIR, profileName + ".json");
        if (!file.exists()) {
            return null;
        }

        ObjectMapper mapper = new ObjectMapper();
        Map<String, Object> raw = mapper.readValue(file, Map.class);

        // Ujednolicenie typów dla map parametrów (LinkedHashMap) – bez zmiany logiki
        Object headerParams = raw.get("parametryNaglowek");
        if (headerParams instanceof Map) {
            raw.put("parametryNaglowek", new LinkedHashMap<>((Map<?, ?>) headerParams));
        } else {
            raw.put("parametryNaglowek", new LinkedHashMap<String, String>());
        }

        Object positionParams = raw.get("parametryPozycje");
        if (positionParams instanceof Map) {
            raw.put("parametryPozycje", new LinkedHashMap<>((Map<?, ?>) positionParams));
        } else {
            raw.put("parametryPozycje", new LinkedHashMap<String, String>());
        }

        return raw;
    }

    /**
     * Zwraca listę dostępnych profili.
     */
    public static List<String> listProfiles() {
        File dir = new File(PROFILE_DIR);
        if (!dir.exists()) {
            return List.of();
        }
        File[] files = dir.listFiles((d, name) -> name.endsWith(".json"));
        List<String> profiles = new ArrayList<>();
        if (files != null) {
            for (File f : files) {
                profiles.add(f.getName().replace(".json", ""));
            }
        }
        return profiles;
    }

    // --- Gettery pomocnicze (istniejące + NOWE) ---

    public static String getHeaderFunction(Map<String, Object> profile) {
        if (profile == null) return null;
        Object f = profile.get("funkcjaNaglowek");
        return (f instanceof String) ? (String) f : null;
    }

    public static String getPositionsFunction(Map<String, Object> profile) {
        if (profile == null) return null;
        Object f = profile.get("funkcjaPozycje");
        return (f instanceof String) ? (String) f : null;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, String> getHeaderParamMap(Map<String, Object> profile) {
        if (profile == null) return new LinkedHashMap<>();
        Object m = profile.get("parametryNaglowek");
        return (m instanceof Map) ? new LinkedHashMap<>((Map<String, String>) m) : new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    public static Map<String, String> getPositionsParamMap(Map<String, Object> profile) {
        if (profile == null) return new LinkedHashMap<>();
        Object m = profile.get("parametryPozycje");
        return (m instanceof Map) ? new LinkedHashMap<>((Map<String, String>) m) : new LinkedHashMap<>();
    }

    // --- NOWE GETTERY: tabele, kolumny wiążące, parametr linkujący ---

    public static String getHeaderTable(Map<String, Object> profile) {
        if (profile == null) return null;
        Object t = profile.get("tabelaNaglowek");
        return (t instanceof String) ? (String) t : null;
    }

    public static String getPositionsTable(Map<String, Object> profile) {
        if (profile == null) return null;
        Object t = profile.get("tabelaPozycje");
        return (t instanceof String) ? (String) t : null;
    }

    public static String getHeaderLinkColumn(Map<String, Object> profile) {
        if (profile == null) return null;
        Object c = profile.get("kolumnaWiazacaNaglowek");
        return (c instanceof String) ? (String) c : null;
    }

    public static String getPositionsLinkColumn(Map<String, Object> profile) {
        if (profile == null) return null;
        Object c = profile.get("kolumnaWiazacaPozycje");
        return (c instanceof String) ? (String) c : null;
    }

    public static String getPositionsIdDokParam(Map<String, Object> profile) {
        if (profile == null) return null;
        Object p = profile.get("paramIdDokPozycje");
        return (p instanceof String) ? (String) p : null;
    }
}
