
package com.magazyn.utils;

import javax.swing.*;
import javax.swing.border.Border;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.dnd.*;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Prosty wrapper DnD: podłącz do dowolnego JComponent (np. JTable, JPanel, JScrollPane).
 * Wywoła Listener.filesDropped(...) dla listy upuszczonych plików i zapewni podświetlenie podczas drag.
 */
public class FileDrop extends DropTargetAdapter {

    private final JComponent target;
    private final Listener listener;

    // Podświetlenie
    private Color originalBg;
    private Border originalBorder;
    private final Color highlightBg = new Color(255, 255, 210); // jasny żółty
    private final Border highlightBorder = BorderFactory.createLineBorder(new Color(255, 200, 0), 2);

    public interface Listener {
        void filesDropped(File[] files);
    }

    /** Konstruktor uniwersalny: działa z JTable, JPanel, JScrollPane itd. */
    public FileDrop(JComponent target, Listener listener) {
        this.target = target;
        this.listener = listener;
        // Zapamiętaj stan wizualny
        this.originalBg = target.getBackground();
        this.originalBorder = (target instanceof JComponent) ? ((JComponent) target).getBorder() : null;
        // Akceptuj kopiowanie i przenoszenie; aktywne od razu
        new DropTarget(target, DnDConstants.ACTION_COPY_OR_MOVE, this, true);
    }

    /** Wygodny konstruktor dla JTable (zgodność wstecz) */
    public FileDrop(JTable table, Listener listener) {
        this((JComponent) table, listener);
    }

    /** Wygodny konstruktor dla JPanel (zgodność wstecz) */
    public FileDrop(JPanel panel, Listener listener) {
        this((JComponent) panel, listener);
    }

    @Override
    public void dragEnter(DropTargetDragEvent dtde) {
        try {
            // Podświetlenie tła i ramki podczas drag
            target.setOpaque(true);
            target.setBackground(highlightBg);
            if (target instanceof JComponent) {
                ((JComponent) target).setBorder(highlightBorder);
            }
            target.repaint();
        } catch (Exception ignore) {}
    }

    @Override
    public void dragExit(DropTargetEvent dte) {
        restoreVisuals();
    }

    @Override
    public void drop(DropTargetDropEvent event) {
        try {
            Transferable t = event.getTransferable();

            // Priorytet: lista plików
            if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                event.acceptDrop(event.getDropAction());
                @SuppressWarnings("unchecked")
                List<File> files = (List<File>) t.getTransferData(DataFlavor.javaFileListFlavor);
                if (files != null && !files.isEmpty()) {
                    listener.filesDropped(files.toArray(new File[0]));
                }
                event.dropComplete(true);
                restoreVisuals();
                return;
            }

            // Fallback: ścieżki jako tekst/URI
            if (t.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                event.acceptDrop(event.getDropAction());
                String data = (String) t.getTransferData(DataFlavor.stringFlavor);
                List<File> files = parsePathsFromString(data);
                if (!files.isEmpty()) {
                    listener.filesDropped(files.toArray(new File[0]));
                    event.dropComplete(true);
                    restoreVisuals();
                    return;
                }
            }

            // Nieobsługiwany flavor
            event.rejectDrop();
            restoreVisuals();

        } catch (Exception ex) {
            event.rejectDrop();
            restoreVisuals();
            ex.printStackTrace();
            JOptionPane.showMessageDialog(target, "Błąd przeciągania: " + ex.getMessage(),
                    "Błąd DnD", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void restoreVisuals() {
        try {
            target.setBackground(originalBg);
            target.setOpaque(true);
            if (target instanceof JComponent) {
                ((JComponent) target).setBorder(originalBorder);
            }
            target.repaint();
        } catch (Exception ignore) {}
    }

    /** Prosty parser: rozbija tekst na linie, filtruje istniejące ścieżki. */
    private List<File> parsePathsFromString(String data) {
        List<File> files = new ArrayList<>();
        if (data == null) return files;
        for (String line : data.split("\\r?\\n")) {
            String s = line.trim();
            if (s.isEmpty()) continue;

            // URI "file:///..." → spróbuj zdekodować
            try {
                if (s.startsWith("file:/")) {
                    java.net.URI uri = new java.net.URI(s);
                    File f = new File(uri);
                    if (f.exists()) {
                        files.add(f);
                        continue;
                    }
                }
            } catch (Exception ignore) {}

            // Zwykła ścieżka plikowa
            File f = new File(s);
            if (f.exists()) {
                files.add(f);
            }
        }
        return files;
    }
}
/*
package com.magazyn.utils;

import javax.swing.*;
import java.awt.datatransfer.*;
import java.awt.dnd.*;
import java.io.File;

public class FileDrop extends DropTargetAdapter {

    private final javax.swing.JPanel panel;
    private final Listener listener;

    public interface Listener {
        void filesDropped(File[] files);
    }

    public FileDrop(JPanel panel, Listener listener) {
        this.panel = panel;
        this.listener = listener;
        new DropTarget(panel, DnDConstants.ACTION_COPY, this, true);
    }

    @Override
    public void drop(DropTargetDropEvent event) {
        try {
            event.acceptDrop(DnDConstants.ACTION_COPY);
            Transferable t = event.getTransferable();
            java.util.List<File> files = (java.util.List<File>)
                    t.getTransferData(DataFlavor.javaFileListFlavor);
            listener.filesDropped(files.toArray(new File[0]));
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }
}*/
