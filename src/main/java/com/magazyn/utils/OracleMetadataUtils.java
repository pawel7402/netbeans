package com.magazyn.utils;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.*;
import java.util.List;

public class OracleMetadataUtils {

    public static List<String> getTableColumns(String tableName) throws Exception {
        List<String> columns = new ArrayList<>();
        String sql = "SELECT COLUMN_NAME FROM ALL_TAB_COLUMNS WHERE TABLE_NAME = ? ORDER BY COLUMN_NAME";

        System.out.println("Łączę z Oracle, pobieram kolumny dla: " + tableName);
        try (Connection conn = OracleConnectionManager.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, tableName.toUpperCase());

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String columnName = new String(
                            rs.getString("COLUMN_NAME").getBytes("ISO-8859-2"),
                            "UTF-8"
                    );
                    columns.add(columnName);
                }
            }
        }
        return columns;
    }

    /**
     * Zwraca listę nazw podprogramów (PROCEDURE_NAME) dla wskazanego pakietu w
     * schemacie. Używa ALL_PROCEDURES: - OBJECT_NAME = nazwa pakietu -
     * PROCEDURE_NAME != NULL (nazwa subprogramu)
     */
    public static java.util.List<String> listSubprograms(String schema, String pkg) throws Exception {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (pkg == null || pkg.isBlank()) {
            return out;
        }

        String owner = (schema == null) ? null : schema.trim().toUpperCase(java.util.Locale.ROOT);
        String packageName = pkg.trim().toUpperCase(java.util.Locale.ROOT);

        String sql
                = "SELECT DISTINCT PROCEDURE_NAME "
                + "FROM ALL_PROCEDURES "
                + "WHERE OBJECT_NAME = ? "
                + (owner != null && !owner.isBlank() ? "AND OWNER = ? " : "")
                + "AND PROCEDURE_NAME IS NOT NULL "
                + "ORDER BY PROCEDURE_NAME";

        try (java.sql.Connection conn = OracleConnectionManager.getConnection(); java.sql.PreparedStatement ps = conn.prepareStatement(sql)) {

            int idx = 1;
            ps.setString(idx++, packageName);
            if (owner != null && !owner.isBlank()) {
                ps.setString(idx++, owner);
            }

            try (java.sql.ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String name = rs.getString(1);
                    if (name != null && !name.isBlank()) {
                        out.add(name);
                    }
                }
            }
        }
        return out;
    }

    // ✔ METODA CZYSTA – zwraca listę funkcji
    public static List<String> listOracleFunctions(String owner) throws Exception {
        List<String> funcs = new ArrayList<>();

        String sql = "SELECT procedure_NAME FROM ALL_PROCEDURES "
                + "WHERE  OWNER=? "
                + "AND OBJECT_NAME LIKE 'RATIO_MRP05%' "
                + "AND procedure_NAME IS NOT NULL ORDER BY OBJECT_NAME";

        try (Connection conn = OracleConnectionManager.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, owner.toUpperCase());
            ResultSet rs = ps.executeQuery();

            while (rs.next()) {
                funcs.add(rs.getString(1));
            }
        }
        return funcs;
    }

    /**
     * Zwraca listę nazw podprogramów (funkcji/procedur) dostępnych w podanym
     * schemacie, bez zawężania do pakietu (zbiera zarówno standalone, jak i
     * podprogramy pakietów). Zwracane są unikalne nazwy (bez duplikatów);
     * posortowane alfabetycznie.
     *
     * Uwaga: dla podprogramów pakietowych ALL_PROCEDURES.PROCEDURE_NAME zawiera
     * samą nazwę podprogramu (bez prefiksu pakietu). To wystarcza do wyboru w
     * UI (nazwa subprogramu).
     */
    public static java.util.List<String> listSubprogramsInSchema(String schema) throws Exception {
        java.util.Set<String> out = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (schema == null || schema.isBlank()) {
            return new java.util.ArrayList<>(out);
        }

        String owner = schema.trim().toUpperCase(java.util.Locale.ROOT);

        // a) Subprogramy stanowiące osobne obiekty (standalone): PROCEDURE_NAME IS NULL -> nazwa w OBJECT_NAME
        String sqlStandalone
                = "SELECT DISTINCT OBJECT_NAME "
                + "FROM ALL_PROCEDURES "
                + "WHERE OWNER = ? AND PROCEDURE_NAME IS NULL";

        // b) Subprogramy wewnątrz pakietów: PROCEDURE_NAME IS NOT NULL -> nazwa w PROCEDURE_NAME
        String sqlPackaged
                = "SELECT DISTINCT PROCEDURE_NAME "
                + "FROM ALL_PROCEDURES "
                + "WHERE OWNER = ? AND PROCEDURE_NAME IS NOT NULL";

        try (java.sql.Connection conn = OracleConnectionManager.getConnection()) {
            try (java.sql.PreparedStatement ps = conn.prepareStatement(sqlStandalone)) {
                ps.setString(1, owner);
                try (java.sql.ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String n = rs.getString(1);
                        if (n != null && !n.isBlank()) {
                            out.add(n);
                        }
                    }
                }
            }
            try (java.sql.PreparedStatement ps = conn.prepareStatement(sqlPackaged)) {
                ps.setString(1, owner);
                try (java.sql.ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String n = rs.getString(1);
                        if (n != null && !n.isBlank()) {
                            out.add(n);
                        }
                    }
                }
            }
        }
        return new java.util.ArrayList<>(out);
    }

    // ✔ METODA CZYSTA – zwraca parametry funkcji
    public static List<String> listFunctionParams(String functionName) throws Exception {
        List<String> params = new ArrayList<>();

        String sql = "SELECT ARGUMENT_NAME FROM ALL_ARGUMENTS "
                + "WHERE OBJECT_NAME = ? AND DATA_LEVEL = 0 "
                + "AND ARGUMENT_NAME IS NOT NULL AND PACKAGE_NAME LIKE 'RATIO_MRP05%'"
                + "ORDER BY POSITION";

        try (Connection conn = OracleConnectionManager.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, functionName.toUpperCase());
            ResultSet rs = ps.executeQuery();

            while (rs.next()) {
                params.add(rs.getString(1));
            }
        }
        return params;
    }

    // --- DODANE: pomocnicze automatyczne mapowanie zapisanych parametrów do bieżącej listy (case-insensitive)
    public static Map<String, String> mapParamsCaseInsensitive(Map<String, String> savedParamMap,
            List<String> currentParams) {
        Map<String, String> result = new LinkedHashMap<>();
        if (savedParamMap == null || currentParams == null) {
            return result;
        }

        // indeks: lowerCase -> oryginalna nazwa z aktualnej listy parametrów
        Map<String, String> currentIndex = new HashMap<>();
        for (String p : currentParams) {
            if (p != null) {
                currentIndex.put(p.toLowerCase(Locale.ROOT), p);
            }
        }

        for (Map.Entry<String, String> e : savedParamMap.entrySet()) {
            String savedParamName = e.getKey();
            if (savedParamName == null) {
                continue;
            }
            String matched = currentIndex.get(savedParamName.toLowerCase(Locale.ROOT));
            if (matched != null) {
                // Używamy oryginalnej nazwy parametru z bieżącej funkcji jako klucza
                result.put(matched, e.getValue());
            }
        }
        return result;
    }

// --- DODANE: metadata parametru
    public static final class ParamMeta {

        public final String name;       // ARGUMENT_NAME (może być null dla RETURN — tego nie zwracamy jako param)
        public final String inOut;      // IN, OUT, IN/OUT
        public final String dataType;   // NUMBER, VARCHAR2, DATE, TIMESTAMP, ...
        public final int position;      // kolejność w wywołaniu (1..n)

        public ParamMeta(String name, String inOut, String dataType, int position) {
            this.name = name;
            this.inOut = inOut;
            this.dataType = dataType;
            this.position = position;
        }
    }

// --- DODANE: metadata podprogramu (funkcja/procedura + lista parametrów)
    public static final class SubprogramMeta {

        public final String packageName;     // np. RATIO_MRP05
        public final boolean isFunction;     // true -> ma RETURN (pozycja 0)
        public final List<ParamMeta> params; // tylko parametry użytkowe (bez RETURN)

        public SubprogramMeta(String packageName, boolean isFunction, List<ParamMeta> params) {
            this.packageName = packageName;
            this.isFunction = isFunction;
            this.params = params;
        }
    }

    /**
     * Zwraca pełną metadane podprogramu (funkcja/procedura) w pakietach LIKE
     * 'RATIO_MRP05%': - packageName - isFunction (czy jest RETURN na pozycji 0)
     * - lista parametrów (ARGUMENT_NAME != null, DATA_LEVEL=0) w poprawnej
     * kolejności
     */
    public static SubprogramMeta getSubprogramMeta(String subprogramName) throws Exception {
        String sql = "SELECT PACKAGE_NAME, ARGUMENT_NAME, POSITION, IN_OUT, DATA_TYPE "
                + "FROM ALL_ARGUMENTS "
                + "WHERE OBJECT_NAME = ? AND DATA_LEVEL = 0 "
                + "AND PACKAGE_NAME LIKE 'RATIO_MRP05%' "
                + "ORDER BY POSITION";

        String pkg = null;
        boolean isFunction = false;
        List<ParamMeta> params = new ArrayList<>();

        try (Connection conn = OracleConnectionManager.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, subprogramName.toUpperCase());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (pkg == null) {
                        pkg = rs.getString("PACKAGE_NAME");
                    }

                    String argName = rs.getString("ARGUMENT_NAME");
                    int pos = rs.getInt("POSITION");
                    String inOut = rs.getString("IN_OUT");
                    String dataType = rs.getString("DATA_TYPE");

                    // Funkcja ma RETURN na pozycji 0, gdzie ARGUMENT_NAME jest NULL
                    if (argName == null && pos == 0) {
                        isFunction = true;
                        continue; // RETURN nie dodajemy do listy parametrów
                    }

                    if (argName != null) {
                        params.add(new ParamMeta(argName, inOut, dataType, pos));
                    }
                }
            }
        }
        if (pkg == null) {
            // nie znaleziono – zostaw domyślne
            pkg = "RATIO_MRP05";
        }
        return new SubprogramMeta(pkg, isFunction, params);
    }
}

/*package com.magazyn.utils;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

public class OracleMetadataUtils {

    public static List<String> getTableColumns(String tableName) throws Exception {
        List<String> columns = new ArrayList<>();
        String sql = "SELECT COLUMN_NAME FROM ALL_TAB_COLUMNS WHERE TABLE_NAME = ? ORDER BY COLUMN_NAME";

        System.out.println("Łączę z Oracle, pobieram kolumny dla: " + tableName);
        try (Connection conn = OracleConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, tableName.toUpperCase());

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String columnName = new String(
                            rs.getString("COLUMN_NAME").getBytes("ISO-8859-2"),
                            "UTF-8"
                    );
                    columns.add(columnName);
                }
            }
        }
        return columns;
    }


    // ✔ METODA CZYSTA – zwraca listę funkcji
    public static List<String> listOracleFunctions(String owner) throws Exception {
        List<String> funcs = new ArrayList<>();

        String sql = "SELECT procedure_NAME FROM ALL_PROCEDURES " +
                     "WHERE  OWNER=? " +
                     "AND OBJECT_NAME LIKE 'RATIO_MRP05%' " +
                     "AND procedure_NAME IS NOT NULL ORDER BY OBJECT_NAME";

        try (Connection conn = OracleConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, owner.toUpperCase());
            ResultSet rs = ps.executeQuery();

            while (rs.next()) {
                funcs.add(rs.getString(1));
            }
        }
        return funcs;
    }


    // ✔ METODA CZYSTA – zwraca parametry funkcji
    public static List<String> listFunctionParams(String functionName) throws Exception {
        List<String> params = new ArrayList<>();

        String sql = "SELECT ARGUMENT_NAME FROM ALL_ARGUMENTS " +
                     "WHERE OBJECT_NAME = ? AND DATA_LEVEL = 0 " +
                     "AND ARGUMENT_NAME IS NOT NULL AND PACKAGE_NAME LIKE 'RATIO_MRP05%'" +
                     "ORDER BY POSITION";

        try (Connection conn = OracleConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, functionName.toUpperCase());
            ResultSet rs = ps.executeQuery();

            while (rs.next()) {
                params.add(rs.getString(1));
            }
        }
        return params;
    }
}
 */
