package com.example.myhealth.ui.activity;

import com.google.gson.annotations.SerializedName;

public class ExerciseItem {

    @SerializedName("id")
    public int id;

    @SerializedName("name")
    public String name;

    @SerializedName("description")
    public String description;
}
