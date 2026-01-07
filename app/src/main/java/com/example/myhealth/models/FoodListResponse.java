package com.example.myhealth.models;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class FoodListResponse {

    @SerializedName("member")
    private List<FoodItem> member;

    public List<FoodItem> getMember() {
        return member;
    }
}
