package com.example.myhealth.models;

public class NewFoodRequest {
    public String name;
    public String description; // например можно оставить пустым или заполнить как " "
    public int proteins;
    public int fats;
    public int carbohydrates;
    public int calories;
    public int brandId;
    public int categoryId;

    public NewFoodRequest(String name, String description, int proteins, int fats, int carbohydrates, int calories, int brandId, int categoryId) {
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
