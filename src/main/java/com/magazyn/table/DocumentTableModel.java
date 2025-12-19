
package com.magazyn.table;

import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.List;

public class DocumentTableModel extends AbstractTableModel {
    private String[] columns = { "Import", "NumerDokumentu", "Typ", "Data", "Magazyn", "Uwagi", "LiczbaPozycji" };
    private List<Object[]> rows = new ArrayList<>();

    @Override
    public int getRowCount() { return rows.size(); }
    @Override
    public int getColumnCount() { return columns.length; }
    @Override
    public Object getValueAt(int row, int col) { return rows.get(row)[col]; }
    @Override
    public void setValueAt(Object value, int row, int col) {
        rows.get(row)[col] = value;
        fireTableCellUpdated(row, col);
    }
    @Override
    public boolean isCellEditable(int row, int col) { return col == 0; }
    @Override
    public String getColumnName(int col) { return columns[col]; }
    @Override
    public Class<?> getColumnClass(int col) { return col == 0 ? Boolean.class : Object.class; }

    public void addRow(Object[] row) {
        rows.add(row);
        fireTableRowsInserted(rows.size() - 1, rows.size() - 1);
    }

    public void clear() {
        rows.clear();
        fireTableDataChanged();
    }

    public void setColumns(List<String> newColumns) {
        this.columns = newColumns.toArray(new String[0]);
        fireTableStructureChanged();
    }
}
