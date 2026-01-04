package com.example.myhealth.models;

import com.example.myhealth.ui.activity.ExerciseItem;
import com.google.gson.annotations.SerializedName;
import java.util.List;

public class ExerciseListResponse {

    @SerializedName("member")
    public List<ExerciseItem> member;
}
