package com.example.myhealth.models

import com.example.myhealth.ui.activity.CurrentUserResponse
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class FractionalContractTest {
    private val gson = Gson()
    @Test fun readsFractionalAndLegacyIntegerNutrients() {
        val food = gson.fromJson("""{"id":1,"proteins":0.1,"fats":2,"carbohydrates":3.75,"calories":34}""", FoodItem::class.java)
        assertEquals(0.1, food.proteins, 0.0)
        assertEquals(2.0, food.fats, 0.0)
        assertEquals(3.75, food.carbohydrates, 0.0)
    }
    @Test fun sendsFractionalNutrientsAsJsonNumbers() {
        val json = JsonParser.parseString(gson.toJson(FoodRequest("Food", "", 0.1, 0.0, 2.25, 12, 1, 2))).asJsonObject
        assertEquals(0.1, json["proteins"].asDouble, 0.0)
        assertEquals(2.25, json["carbohydrates"].asDouble, 0.0)
        assertTrue(json["proteins"].asJsonPrimitive.isNumber)
        assertEquals(1, json["brandId"].asInt)
    }
    @Test fun preservesTargetWeightThroughRegistrationAndProfile() {
        val request = RegisterRequest("a@b.test", "Name", 180, 72.55, "2000-01-01", "password")
        val json = JsonParser.parseString(gson.toJson(request)).asJsonObject
        assertEquals(72.55, json["targetWeight"].asDouble, 0.0)
        val user = gson.fromJson("""{"targetWeight":72.55}""", CurrentUserResponse::class.java)
        assertEquals(72.55, user.targetWeight, 0.0)
    }
}
