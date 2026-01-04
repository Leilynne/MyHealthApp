package com.example.myhealth.models;

import com.google.gson.annotations.SerializedName;

public class HeartParameterResponse {

    @SerializedName("arm")
    private String arm;

    @SerializedName("heartbeat")
    private int heartbeat;

    @SerializedName("systola")
    private int systola;

    @SerializedName("diastola")
    private int diastola;


    public String getArm() {
        return arm;
    }

    public int getHeartbeat() {
        return heartbeat;
    }

    public int getSystola() {
        return systola;
    }

    public int getDiastola() {
        return diastola;
    }
}
