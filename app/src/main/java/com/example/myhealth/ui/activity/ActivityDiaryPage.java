package com.example.myhealth.ui.activity;

import java.util.List;
public final class ActivityDiaryPage {
    public List<Item> member;
    public int totalItems, page, itemsPerPage;
    public static final class Item {
        public int id;
        public String source, sourcePackage, name;
        public Integer exerciseType;
        public long startMs, endMs, durationSeconds;
        public Double calories;
    }
}
