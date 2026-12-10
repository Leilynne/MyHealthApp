package com.example.myhealth.ui.diary;

import java.util.List;

public class FoodIntakeResponse {
    public int totalItems;
    private List<FoodIntakeItem> member;

    public List<FoodIntakeItem> getMember() {
        return member;
    }
}