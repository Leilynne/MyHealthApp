package com.example.myhealth.models;

public class HeartParameterRequest {
    private String arm;
    private int heartbeat;
    private int systola;
    private int diastola;

    public HeartParameterRequest(String arm, int heartbeat, int systola, int diastola) {
        this.arm = arm;
        this.heartbeat = heartbeat;
        this.systola = systola;
        this.diastola = diastola;
    }
}
