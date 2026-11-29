package com.example.myhealth.ui.activity;

import com.google.gson.annotations.SerializedName;

public class CurrentUserResponse {
    private String email;
    private String name;

    @SerializedName("targetWeight")
    private double targetWeight;
    private int height;

    private String dateOfBirth;

    public String getEmail() { return email; }
    public String getName() { return name; }
    public double getTargetWeight() { return targetWeight; }
    public String getDateOfBirth() { return dateOfBirth; }

    public int getHeight() { return height; }
}
