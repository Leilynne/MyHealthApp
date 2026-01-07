package com.example.myhealth.models;

import java.util.List;

public class CategoryResponse {
    public List<Member> member;

    public static class Member {
        public int id;
        public String name;
    }
}