package com.example.myhealth.models;

import com.google.gson.annotations.SerializedName;

public class NutrientsResponse {
    @SerializedName("totalCalories")
    private Integer totalCalories;

    @SerializedName("totalFats")
    private float totalFats;

    @SerializedName("totalCarbohydrates")
    private float totalCarbohydrates;

    @SerializedName("totalProteins")
    private float totalProteins;

    public float getTotalFats() { return totalFats; }
    public float getTotalCarbohydrates() { return totalCarbohydrates; }
    public float getTotalProteins() { return totalProteins; }
    public Integer getTotalCalories() { return totalCalories; }
}
