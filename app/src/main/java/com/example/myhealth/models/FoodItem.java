package com.example.myhealth.models;

import com.google.gson.annotations.SerializedName;

public class FoodItem {

    private int id;
    private String name;
    private String description;
    private int proteins;
    private int fats;
    private int carbohydrates;
    private int calories;

    @SerializedName("brandName")
    private String brandName;

    @SerializedName("categoryName")
    private String categoryName;

    public int getId() { return id; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public int getProteins() { return proteins; }
    public int getFats() { return fats; }
    public int getCarbohydrates() { return carbohydrates; }
    public int getCalories() { return calories; }
    public String getBrandName() { return brandName; }
    public String getCategoryName() { return categoryName; }
}
