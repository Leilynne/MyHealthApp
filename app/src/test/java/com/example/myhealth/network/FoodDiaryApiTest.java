package com.example.myhealth.network;

import com.example.myhealth.models.NutrientsResponse;
import com.example.myhealth.ui.diary.AddFoodIntakeRequest;
import com.example.myhealth.ui.diary.FoodIntakeItem;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import okhttp3.Request;
import okio.Buffer;

import static org.junit.Assert.*;

public class FoodDiaryApiTest {
    @Test
    public void diaryAndSummaryUseExplicitDatesWithoutLegacyPeriod() {
        ApiService api = ApiClient.getApiService();
        Request day = api.getCollectionPage("food-intake",1,30,java.util.Map.of("date","2024-02-29")).request();
        assertEquals("2024-02-29", day.url().queryParameter("date"));
        Request range = api.getNutrientsForDates("Bearer fixture", "2024-02-28", "2024-03-01").request();
        assertEquals("2024-02-28", range.url().queryParameter("dateFrom"));
        assertEquals("2024-03-01", range.url().queryParameter("dateTo"));
        assertNull(range.url().queryParameter("period"));
        assertEquals("Bearer fixture", range.header("Authorization"));
    }

    @Test
    public void creationCarriesSelectedDateAndDeletionUsesEntryId() throws Exception {
        Request create = ApiClient.getApiService().addFoodIntake("Bearer fixture",
                new AddFoodIntakeRequest("breakfast", 42, 150, "2024-02-29")).request();
        Buffer body = new Buffer();
        create.body().writeTo(body);
        JsonObject json = JsonParser.parseString(body.readUtf8()).getAsJsonObject();
        assertEquals("2024-02-29", json.get("date").getAsString());
        assertEquals(42, json.get("foodId").getAsInt());
        assertEquals(150, json.get("amount").getAsInt());
        FoodIntakeItem item = new Gson().fromJson(
                "{\"id\":501,\"foodId\":42,\"date\":\"2024-02-29\"}", FoodIntakeItem.class);
        Request delete = ApiClient.getApiService().deleteFoodIntakeById("Bearer fixture", item.getId()).request();
        assertEquals("DELETE", delete.method());
        assertEquals("/api/food-intake/501", delete.url().encodedPath());
        assertNull(delete.url().queryParameter("type"));
        assertEquals("2024-02-29", item.getDate());
    }

    @Test
    public void caloriesDistinguishZeroFromAnAbsentTotal() {
        Gson gson = new Gson();
        NutrientsResponse totals = gson.fromJson("{\"totalCalories\":390,\"totalProteins\":20.25}", NutrientsResponse.class);
        assertEquals(Integer.valueOf(390), totals.getTotalCalories());
        assertEquals(20.25f, totals.getTotalProteins(), 0f);
        assertEquals(Integer.valueOf(0), gson.fromJson("{\"totalCalories\":0}", NutrientsResponse.class).getTotalCalories());
        assertNull(gson.fromJson("{}", NutrientsResponse.class).getTotalCalories());
    }
}
