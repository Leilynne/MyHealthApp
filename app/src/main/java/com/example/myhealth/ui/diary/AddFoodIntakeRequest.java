package com.example.myhealth.ui.diary;

public class AddFoodIntakeRequest {

    private String type; // breakfast / lunch / dinner
    private int foodId;
    private int amount;

    public AddFoodIntakeRequest(String type, int foodId, int amount) {
        this.type = type;
        this.foodId = foodId;
        this.amount = amount;
    }

    public String getType() {
        return type;
    }

    public int getFoodId() {
        return foodId;
    }

    public int getAmount() {
        return amount;
    }
}
