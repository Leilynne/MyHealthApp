package com.example.myhealth.models;

public class RegisterResponse {

    private String token;
    private String refreshToken;

    public String getRefreshToken() { return refreshToken; }


    public String getToken() {
        return token;
    }
}
