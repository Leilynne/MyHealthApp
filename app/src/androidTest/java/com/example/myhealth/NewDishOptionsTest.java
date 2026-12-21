package com.example.myhealth;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.ui.diary.NewCustomDishActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static androidx.test.espresso.action.ViewActions.click;

/** Control each HTTP completion independently to reproduce the false retry button. */
@RunWith(AndroidJUnit4.class)
public class NewDishOptionsTest {
    @org.junit.Rule public final androidx.compose.ui.test.junit4.ComposeTestRule compose = FoodCatalogComposeActions.rule();
    private static final String SAVE="productSave", RETRY="productRetry", PROGRESS="productProgress", STATUS="productStatus", BRAND="productBrand", CATEGORY="productCategory";
    private void input(String field, String value) { FoodComposeActions.input(compose, "product_" + field, value); }
    private void clickTag(String tag) { FoodComposeActions.click(compose, tag); }
    private String text(String tag) { return FoodComposeActions.text(compose, tag); }
    private boolean enabled(String tag) { return FoodComposeActions.enabled(compose, tag); }
    private boolean exists(String tag) { return FoodComposeActions.exists(compose, tag); }

    private final CountDownLatch brandsGate = new CountDownLatch(1);
    private final CountDownLatch categoriesGate = new CountDownLatch(1);
    private final AtomicInteger brandRequests = new AtomicInteger();
    private final AtomicInteger categoryRequests = new AtomicInteger();
    private final AtomicInteger saveRequests = new AtomicInteger();
    private volatile CountDownLatch saveGate = new CountDownLatch(0);
    private volatile boolean saveSucceeds;
    private volatile boolean failFirstCategory;
    private volatile boolean pagedBrands;
    private volatile int savedBrand;
    private SharedPreferences preferences;
    private String originalToken, originalSession;
    private Field serviceField;
    private Object originalService;

    @Before
    public void setUp() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);
        originalToken = preferences.getString("auth_token", null);
        originalSession = preferences.getString("health_session_id", null);
        preferences.edit().putString("auth_token", "fixture-only").putString("health_session_id", "new-product-fixture").commit();
        ApiService mock = new Retrofit.Builder().baseUrl("https://fixture.invalid/")
                .client(new OkHttpClient.Builder().addInterceptor(chain -> respond(chain.request())).build())
                .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        serviceField = ApiClient.class.getDeclaredField("apiService");
        serviceField.setAccessible(true);
        originalService = serviceField.get(null);
        serviceField.set(null, mock);
    }

    @After
    public void tearDown() throws Exception {
        brandsGate.countDown();
        categoriesGate.countDown();
        saveGate.countDown();
        if (serviceField != null) serviceField.set(null, originalService);
        if (preferences != null) {
            SharedPreferences.Editor editor = preferences.edit();
            if (originalToken == null) editor.remove("auth_token"); else editor.putString("auth_token", originalToken);
            if (originalSession == null) editor.remove("health_session_id"); else editor.putString("health_session_id", originalSession);
            editor.commit();
        }
    }

    @Test
    public void brandsFinishingFirstDoNotShowRetryWhileCategoriesArePending() {
        checkCompletionOrder(true);
    }

    @Test
    public void categoriesFinishingFirstDoNotShowRetryWhileBrandsArePending() {
        checkCompletionOrder(false);
    }

    private void checkCompletionOrder(boolean brandsFirst) {
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launch(NewCustomDishActivity.class)) {
            await(() -> brandRequests.get() == 1 && categoryRequests.get() == 1);
            assertLoading();
            if (brandsFirst) brandsGate.countDown(); else categoriesGate.countDown();
            String first = brandsFirst ? BRAND : CATEGORY;
            await(() -> !text(first).equals(InstrumentationRegistry.getInstrumentation().getTargetContext().getString(R.string.choose_option)));
            assertLoading();
            if (brandsFirst) categoriesGate.countDown(); else brandsGate.countDown();
            await(() -> enabled(SAVE));
            assertFalse(exists(RETRY)); assertFalse(exists(PROGRESS)); assertFalse(exists(STATUS));
        }
    }
    @Test public void actualFailureOffersRetryOnlyAfterLoadingAndKeepsTheSuccessfulList() {
        failFirstCategory = true;
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launch(NewCustomDishActivity.class)) {
            await(() -> brandRequests.get() == 1 && categoryRequests.get() == 1);
            categoriesGate.countDown(); assertLoading(); brandsGate.countDown();
            await(() -> exists(RETRY));
            assertFalse(enabled(SAVE)); assertFalse(exists(PROGRESS));
            input("NAME", "Сохранённое название");
            assertEquals("Первый бренд", text(BRAND)); clickTag(RETRY);
            await(() -> enabled(SAVE));
            assertFalse(exists(RETRY)); assertEquals("Сохранённое название", text("product_NAME"));
            assertEquals("Первый бренд", text(BRAND));
            assertEquals(1, brandRequests.get()); assertEquals(2, categoryRequests.get());
        }
    }
    @Test public void savingFailureReenablesSaveWithoutOfferingAnOptionsRetry() {
        brandsGate.countDown(); categoriesGate.countDown();
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launch(NewCustomDishActivity.class)) {
            await(() -> enabled(SAVE));
            input("NAME", "Тестовое блюдо"); input("CALORIES", "200"); input("PROTEINS", "10"); input("FATS", "5"); input("CARBS", "25"); clickTag(SAVE);
            await(() -> saveRequests.get() == 1 && enabled(SAVE));
            assertFalse(exists(RETRY)); assertEquals("Тестовое блюдо", text("product_NAME"));
            assertEquals(1, brandRequests.get()); assertEquals(1, categoryRequests.get());
        }
    }
    @Test public void brandOnLaterPageIsSelectedAndSentById() {
        pagedBrands = true; brandsGate.countDown(); categoriesGate.countDown();
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launch(NewCustomDishActivity.class)) {
            await(() -> enabled(SAVE)); clickTag(BRAND);
            await(() -> pickerReady(false));
            OptionPickerComposeActions.next(compose);
            await(() -> pickerReady(true)); OptionPickerComposeActions.select(compose,0);
            await(() -> text(BRAND).equals("Бренд 31"));
            input("NAME", "Постраничный выбор"); input("CALORIES", "100");
            for (String f : new String[]{"PROTEINS","FATS","CARBS"}) input(f, "0");
            clickTag(SAVE); await(() -> saveRequests.get()==1); assertEquals(31,savedBrand);
        }
    }
    @Test public void recreationDuringSaveKeepsDraftAndSingleRequest() {
        brandsGate.countDown(); categoriesGate.countDown(); saveGate = new CountDownLatch(1);
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launch(NewCustomDishActivity.class)) {
            await(() -> enabled(SAVE)); fillAndSave(); await(() -> saveRequests.get() == 1);
            scenario.recreate();
            assertEquals("Черновик", text("product_NAME")); assertEquals("2,5", text("product_PROTEINS")); assertFalse(enabled(SAVE));
            assertEquals(1, saveRequests.get()); assertEquals(1, brandRequests.get()); assertEquals(1, categoryRequests.get());
            saveGate.countDown(); await(() -> enabled(SAVE)); assertEquals(1, saveRequests.get());
        }
    }
    @Test public void accountChangeDuringSaveClosesOldForm() {
        brandsGate.countDown(); categoriesGate.countDown(); saveGate = new CountDownLatch(1);
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launch(NewCustomDishActivity.class)) {
            await(() -> enabled(SAVE)); fillAndSave(); await(() -> saveRequests.get() == 1);
            preferences.edit().putString("auth_token", "another-token").putString("health_session_id", "another-account").commit();
            await(() -> scenario.getState() == androidx.lifecycle.Lifecycle.State.DESTROYED);
            saveGate.countDown(); assertEquals(1, saveRequests.get());
        }
    }
    @Test public void successfulCreationReturnsIdAcrossRecreation() {
        brandsGate.countDown(); categoriesGate.countDown(); saveGate = new CountDownLatch(1); saveSucceeds = true;
        android.content.Intent intent = new android.content.Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), NewCustomDishActivity.class);
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launchActivityForResult(intent)) {
            await(() -> enabled(SAVE)); fillAndSave(); await(() -> saveRequests.get() == 1);
            scenario.recreate(); FormToastAssertions.shown(R.string.product_saved, () -> saveGate.countDown());
            android.app.Instrumentation.ActivityResult result = scenario.getResult();
            assertEquals(android.app.Activity.RESULT_OK, result.getResultCode()); assertEquals(42, result.getResultData().getIntExtra("food_id", -1)); assertEquals(1, saveRequests.get());
        }
    }
    @Test public void numericPasteAndValidationKeepDraftWithoutRequest() {
        brandsGate.countDown(); categoriesGate.countDown();
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launch(NewCustomDishActivity.class)) {
            await(() -> enabled(SAVE)); clickTag(SAVE);
            assertEquals(0, saveRequests.get());
            assertTrue(FoodComposeActions.hasError(compose, "product_NAME"));
            assertTrue(FoodComposeActions.hasError(compose, "product_CALORIES"));
            input("CALORIES", "2147483647"); input("CALORIES", "2147483648"); assertEquals("2147483647", text("product_CALORIES"));
            input("PROTEINS", "72,123456"); input("PROTEINS", "72,1234567"); assertEquals("72,123456", text("product_PROTEINS"));
            input("NAME", "Черновик"); scenario.recreate(); assertEquals("Черновик", text("product_NAME"));
            assertEquals(0, saveRequests.get());
        }
    }
    @Test public void actualKeyboardDoneKeepsDraftWithoutSubmitting() {
        brandsGate.countDown(); categoriesGate.countDown();
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launch(NewCustomDishActivity.class)) {
            await(() -> enabled(SAVE)); FoodComposeActions.keyboardDone(compose, scenario); assertEquals(0, saveRequests.get());
        }
    }
    private void fillAndSave() {
        input("NAME", "Черновик"); input("CALORIES", "123"); input("PROTEINS", "2,5"); input("FATS", "0"); input("CARBS", "10.25"); clickTag(SAVE);
    }

    private boolean pickerReady(boolean lastPage) { return OptionPickerComposeActions.ready(compose,lastPage); }

    private void assertLoading() { assertFalse(exists(RETRY)); assertTrue(exists(PROGRESS)); assertFalse(enabled(SAVE)); }

    private void await(BooleanSupplier condition) {
        long deadline = android.os.SystemClock.elapsedRealtime() + 5000;
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            if (condition.getAsBoolean()) return;
            android.os.SystemClock.sleep(30);
        }
        fail("Timed out waiting for form state");
    }

    private Response respond(Request request) throws IOException {
        String path = request.url().encodedPath();
        String body;
        int status = 200;
        if (path.equals("/api/brand")) {
            brandRequests.incrementAndGet();
            waitFor(brandsGate);
            if(pagedBrands){
                com.google.gson.JsonObject data=new com.google.gson.JsonObject();data.addProperty("totalItems",31);
                com.google.gson.JsonArray members=new com.google.gson.JsonArray();
                int page=Integer.parseInt(request.url().queryParameter("page"));
                for(int i=(page-1)*30+1;i<=Math.min(page*30,31);i++){
                    com.google.gson.JsonObject member=new com.google.gson.JsonObject();member.addProperty("id",i);member.addProperty("name","Бренд "+i);members.add(member);
                }data.add("member",members);body=data.toString();
            }else body = "{\"totalItems\":2,\"member\":[{\"id\":1,\"name\":\"Первый бренд\"},{\"id\":2,\"name\":\"Второй бренд\"}]}";
        } else if (path.equals("/api/category")) {
            int attempt = categoryRequests.incrementAndGet();
            waitFor(categoriesGate);
            if (failFirstCategory && attempt == 1) { status = 503; body = "{}"; }
            else body = "{\"totalItems\":1,\"member\":[{\"id\":3,\"name\":\"Категория\"}]}";
        } else if (path.equals("/api/food") && request.method().equals("POST")) {
            okio.Buffer buffer=new okio.Buffer();request.body().writeTo(buffer);
            savedBrand=com.google.gson.JsonParser.parseString(buffer.readUtf8()).getAsJsonObject().get("brandId").getAsInt();
            assertEquals("new-product-fixture", request.tag(com.example.myhealth.network.SessionScope.class).getId());
            saveRequests.incrementAndGet();
            waitFor(saveGate);
            status = saveSucceeds ? 201 : 503;
            body = saveSucceeds ? "{\"id\":42}" : "{}";
        } else throw new IOException("Unexpected fixture request: " + request.url());
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("Fixture")
                .body(ResponseBody.create(MediaType.get("application/json"), body)).build();
    }

    private void waitFor(CountDownLatch gate) throws IOException {
        try {
            if (!gate.await(8, TimeUnit.SECONDS)) throw new IOException("Fixture gate timed out");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException(error);
        }
    }
}
