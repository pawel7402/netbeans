/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.magazyn.model;

import java.util.ArrayList;
import java.util.List;

public class Document {

    private boolean doImport;
    private String typ;
    private String data;
    private String numerZlecenia;
    private String magazyn;
    private String uwagi;
    private String fileName;
    private int liczbaPozycji;

    // private List<Position> positions = new ArrayList<>();
    private List<DocumentItem> positions = new ArrayList<>();

    

    public boolean isDoImport() {
        return doImport;
    }

    public void setDoImport(boolean doImport) {
        this.doImport = doImport;
    }

    public String getTyp() {
        return typ;
    }

    public void setTyp(String typ) {
        this.typ = typ;
    }

    public String getData() {
        return data;
    }

    public void setData(String data) {
        this.data = data;
    }

    public String getNumerZlecenia() {
        return numerZlecenia;
    }

    public void setNumerZlecenia(String numerZlecenia) {
        this.numerZlecenia = numerZlecenia;
    }

    public String getMagazyn() {
        return magazyn;
    }

    public void setMagazyn(String magazyn) {
        this.magazyn = magazyn;
    }

    public String getUwagi() {
        return uwagi;
    }

    public void setUwagi(String uwagi) {
        this.uwagi = uwagi;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public int getLiczbaPozycji() {
        return liczbaPozycji;
    }

    public void setLiczbaPozycji(int liczbaPozycji) {
        this.liczbaPozycji = liczbaPozycji;
    }


    public List<DocumentItem> getPositions() {
        return positions;
    }
}
