/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.magazyn.model;

import java.util.ArrayList;
import java.util.List;

public class DocumentHeader {
    public String type;         // PZ/MM/RW/PW/WZ
    public String date;
    public String number;
    public String magazyn;
    public String uwagi;

    public List<DocumentPosition> pozycje = new ArrayList<>();
}
