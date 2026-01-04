package com.example.myhealth.ui.activity;

public enum TimePeriod {
    DAY("day"),
    WEEK("week"),
    MONTH("month");

    private final String apiValue;

    TimePeriod(String apiValue) {
        this.apiValue = apiValue;
    }

    public String getApiValue() {
        return apiValue;
    }

    @Override
    public String toString() {
        switch (this) {
            case DAY: return "День";
            case WEEK: return "Неделя";
            case MONTH: return "Месяц";
        }
        return super.toString();
    }
}
