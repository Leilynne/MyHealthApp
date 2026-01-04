package com.example.myhealth.models;

import com.google.gson.annotations.SerializedName;

public class ExerciseDetailResponse {

    @SerializedName("id")
    public int id;

    @SerializedName("name")
    public String name;

    @SerializedName("description")
    public String description;

    @SerializedName("kcalPerHour")
    public int kcalPerHour;
}
