
package com.magazyn.table;

import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.List;

public class PositionTableModel extends AbstractTableModel {
    private String[] cols = { "NumerDokumentu", "LP", "Indeks", "Nazwa", "Ilość", "JM" };
    private List<Object[]> rows = new ArrayList<>();

    @Override
    public int getRowCount() { return rows.size(); }
    @Override
    public int getColumnCount() { return cols.length; }
    @Override
    public String getColumnName(int column) { return cols[column]; }
    @Override
    public Object getValueAt(int rowIndex, int columnIndex) { return rows.get(rowIndex)[columnIndex]; }
    @Override
    public Class<?> getColumnClass(int col) { return Object.class; }

    public void setColumns(List<String> newColumns) {
        this.cols = newColumns.toArray(new String[0]);
        fireTableStructureChanged();
    }

    public void setRows(List<Object[]> newRows) {
        this.rows = newRows;
        fireTableDataChanged();
    }

    public void clear() {
        rows.clear();
        fireTableDataChanged();
    }
}
