package com.example.myhealth.models;


import com.google.gson.annotations.SerializedName;

public class FoodRequest {

    private String name;
    private String description;
    private int proteins;
    private int fats;
    private int carbohydrates;
    private int calories;

    @SerializedName("brandId")
    private int brandId;

    @SerializedName("categoryId")
    private int categoryId;

    public FoodRequest(String name, String description, int proteins, int fats,
                       int carbohydrates, int calories, int brandId, int categoryId) {
        this.name = name;
        this.description = description;
        this.proteins = proteins;
        this.fats = fats;
        this.carbohydrates = carbohydrates;
        this.calories = calories;
        this.brandId = brandId;
        this.categoryId = categoryId;
    }
}