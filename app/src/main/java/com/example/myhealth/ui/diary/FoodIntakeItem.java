package com.example.myhealth.ui.diary;

import com.google.gson.annotations.SerializedName;

public class FoodIntakeItem {

    @SerializedName("id")
    private int id;

    @SerializedName("type")
    private String type;

    @SerializedName("foodId")
    private int foodId;

    @SerializedName("foodName")
    private String foodName;

    @SerializedName("amount")
    private int amount;

    @SerializedName("date")
    private String date;

    public String getDate() {
        return date;
    }

    public int getId() {
        return id;
    }

    public String getType() {
        return type;
    }

    public int getFoodId() {
        return foodId;
    }

    public String getFoodName() {
        return foodName;
    }

    public int getAmount() {
        return amount;
    }


}
