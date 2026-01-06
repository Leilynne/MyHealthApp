package com.example.myhealth.models;

import com.google.gson.annotations.SerializedName;

public class UserResponse {
    private String email;
    private String name;

    @SerializedName("targetWeight")
    private int targetWeight;

    private String dateOfBirth;

    public String getEmail() { return email; }
    public String getName() { return name; }
    public int getTargetWeight() { return targetWeight; }
    public String getDateOfBirth() { return dateOfBirth; }
}
