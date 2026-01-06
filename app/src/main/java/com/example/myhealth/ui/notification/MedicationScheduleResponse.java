package com.example.myhealth.ui.notification;


public class MedicationScheduleResponse {
    private int medicationScheduleId;
    private String timeOfDay;
    private int medicineId;
    private String medicineName;

    public int getMedicationScheduleId() { return medicationScheduleId; }
    public String getTimeOfDay() { return timeOfDay; }
    public int getMedicineId() { return medicineId; }
    public String getMedicineName() { return medicineName; }
}
