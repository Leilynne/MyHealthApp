package com.example.myhealth.models;

public class RegisterRequest {

    private String email;
    private String name;
    private int height;
    private int targetWeight;
    private String dateOfBirth;

    private String password;

    public RegisterRequest(String email, String name, int height, int targetWeight, String dateOfBirth, String password) {
        this.email = email;
        this.name = name;
        this.height = height;
        this.targetWeight = targetWeight;
        this.dateOfBirth = dateOfBirth;
        this.password = password;
    }
}
