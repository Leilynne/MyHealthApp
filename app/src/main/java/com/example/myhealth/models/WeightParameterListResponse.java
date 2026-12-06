package com.example.myhealth.models;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class WeightParameterListResponse {
    public int totalItems;
    @SerializedName(value = "member", alternate = {"hydra:member"})
    public List<WeightParameterResponse> member;
}
