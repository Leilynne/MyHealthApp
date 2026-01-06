package com.example.myhealth.ui.notification;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public class MedicineResponse {
    @SerializedName("member")
    private List<Medicine> member;

    public List<Medicine> getMember() { return member; }
}