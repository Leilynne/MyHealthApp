package com.example.myhealth.ui.diary;

public class AddFoodIntakeRequest {

    private String type;
    private int foodId;
    private int amount;
    private String date;

    public AddFoodIntakeRequest(String type, int foodId, int amount) {
        this(type, foodId, amount, null);
    }

    public AddFoodIntakeRequest(String type, int foodId, int amount, String date) {
        this.type = type;
        this.foodId = foodId;
        this.amount = amount;
        this.date = date;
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

    public String getDate() {
        return date;
    }
}
