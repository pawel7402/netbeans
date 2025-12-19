/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 */


package com.magazyn.magazyncsvimporter;

import com.magazyn.gui.LoginForm;
import java.awt.EventQueue;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;

/**
 * Główna klasa startowa aplikacji
 * @author Pawel
 */
public class MagazynCSVImporter {

    public static void main(String[] args) {
        // Ustawienie FlatLaf (opcjonalne)
        try {
            UIManager.setLookAndFeel(new com.formdev.flatlaf.FlatLightLaf());
        } catch (UnsupportedLookAndFeelException e) {
            System.err.println("Nie udało się ustawić FlatLaf: " + e.getMessage());
        }

        // Uruchomienie GUI w Event Dispatch Thread
        EventQueue.invokeLater(() -> {
            new LoginForm().setVisible(true);
        });
    }
}
