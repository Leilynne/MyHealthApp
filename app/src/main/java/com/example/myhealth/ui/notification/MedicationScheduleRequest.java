package com.example.myhealth.ui.notification;

public class MedicationScheduleRequest {
    private String timeOfDay;
    private int medicineId;

    public MedicationScheduleRequest(String timeOfDay, int medicineId) {
        this.timeOfDay = timeOfDay;
        this.medicineId = medicineId;
    }
}