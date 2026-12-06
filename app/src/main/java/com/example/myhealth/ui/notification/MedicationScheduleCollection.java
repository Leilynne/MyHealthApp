package com.example.myhealth.ui.notification;

import java.util.Collections;
import java.util.List;

/** ApiClient's collection interceptor follows every page before deserializing this response. */
public class MedicationScheduleCollection {
    private List<MedicationScheduleResponse> member;

    public List<MedicationScheduleResponse> getMember() {
        return member == null ? Collections.emptyList() : member;
    }
}
