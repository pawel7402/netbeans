
package com.magazyn.utils;

import java.sql.Connection;
import java.sql.DriverManager;

public class OracleConnectionManager {

    private static String url;
    private static String user;
    private static String password;

    // Konfiguracja połączenia (ustawiana po zalogowaniu)
    public static void configure(String dbUrl, String username, String pass) {
        //url = "jdbc:oracle:thin:@" + dbUrl;
        url = "jdbc:oracle:thin:@" + dbUrl + "?defaultNChar=true";
        user = username;
        password = pass;
    }

    // Utwórz nowe połączenie
    public static Connection getConnection() throws Exception {
        if (url == null || user == null || password == null) {
            throw new IllegalStateException("Brak konfiguracji połączenia. Najpierw zaloguj się.");
        }
        Class.forName("oracle.jdbc.driver.OracleDriver");
        return DriverManager.getConnection(url, user, password);
    }

    // Test połączenia (np. przy logowaniu)
    public static boolean testConnection() {
        try (Connection conn = getConnection()) {
            return conn != null && !conn.isClosed();
        } catch (Exception ex) {
            return false;
        }
    }
}
