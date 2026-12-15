package com.example.myhealth;

import android.content.Context;
import android.content.res.Configuration;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.navigationrail.NavigationRailView;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class DiaryAdaptiveLayoutTest {
    @Test public void mainNavigationUsesRailAndKeepsDiaryTitleInLandscape() throws Exception {
        verifyNavigation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
    }

    @Test public void portraitDiaryButtonsRemainBelowTheAppBar() throws Exception {
        verifyNavigation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }

    private void verifyNavigation(int orientation) throws Exception {
        java.lang.reflect.Field field = com.example.myhealth.network.ApiClient.class.getDeclaredField("apiService");
        field.setAccessible(true);
        Object original = field.get(null);
        com.example.myhealth.network.ApiService mock = new retrofit2.Retrofit.Builder()
            .baseUrl("https://fixture.invalid/")
            .client(new okhttp3.OkHttpClient.Builder().addInterceptor(chain ->
                new okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200).message("Fixture").body(okhttp3.ResponseBody.create(
                        okhttp3.MediaType.get("application/json"), "{\"totalItems\":0,\"member\":[]}")).build()
            ).build()).addConverterFactory(retrofit2.converter.gson.GsonConverterFactory.create())
            .build().create(com.example.myhealth.network.ApiService.class);
        field.set(null, mock);
        try (androidx.test.core.app.ActivityScenario<MainActivity> scenario =
                androidx.test.core.app.ActivityScenario.launch(MainActivity.class)) {
            try {
                scenario.onActivity(activity -> activity.setRequestedOrientation(
                    orientation));
                scenario.recreate();
                scenario.onActivity(activity -> {
                    assertEquals(orientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                        activity.findViewById(R.id.nav_view) instanceof NavigationRailView);
                    ((com.google.android.material.navigation.NavigationBarView) activity.findViewById(R.id.nav_view))
                        .setSelectedItemId(R.id.navigation_activity);
                    androidx.navigation.Navigation.findNavController(activity, R.id.nav_host_fragment_activity_main)
                        .navigate(R.id.fragment_weight_diary);
                });
                androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.exportWeightPdf))
                    .check(androidx.test.espresso.assertion.ViewAssertions.matches(
                        androidx.test.espresso.matcher.ViewMatchers.isDisplayed()));
                scenario.onActivity(activity -> {
                    assertEquals(activity.getString(R.string.weight_diary_title), activity.getSupportActionBar().getTitle());
                    View period = activity.findViewById(R.id.diaryDateRange);
                    View export = activity.findViewById(R.id.exportWeightPdf);
                    int[] first = new int[2], second = new int[2];
                    period.getLocationOnScreen(first);
                    export.getLocationOnScreen(second);
                    if (orientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
                        assertEquals(first[1], second[1]);
                        assertTrue(second[0] > first[0] + period.getWidth());
                    } else {
                        assertTrue(second[1] >= first[1] + period.getHeight());
                    }
                    View appBar = activity.findViewById(androidx.appcompat.R.id.action_bar);
                    int[] barPosition = new int[2];
                    appBar.getLocationOnScreen(barPosition);
                    assertTrue("Period button must remain below the app bar",
                        first[1] >= barPosition[1] + appBar.getHeight());
                    android.graphics.Rect visible = new android.graphics.Rect();
                    assertTrue(period.getGlobalVisibleRect(visible));
                    assertEquals(period.getHeight(), visible.height());
                    assertTrue(export.getGlobalVisibleRect(visible));
                    assertEquals(export.getHeight(), visible.height());
                });
                scenario.onActivity(activity -> {
                    View decor = activity.getWindow().getDecorView();
                    android.graphics.Bitmap screenshot = android.graphics.Bitmap.createBitmap(
                        decor.getWidth(), decor.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
                    decor.draw(new android.graphics.Canvas(screenshot));
                    java.io.File output = new java.io.File(activity.getExternalCacheDir(), orientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        ? "review-landscape-weight.png" : "review-portrait-weight.png");
                    try (java.io.FileOutputStream stream = new java.io.FileOutputStream(output)) {
                        screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream);
                    } catch (java.io.IOException error) {
                        throw new java.io.UncheckedIOException(error);
                    } finally {
                        screenshot.recycle();
                    }
                });
                boolean[] compact = {false};
                scenario.onActivity(activity -> {
                    View navigation = activity.findViewById(R.id.nav_view);
                    compact[0] = navigation.getVisibility() == View.GONE;
                    if (compact[0]) {
                        View profile = activity.findViewById(R.id.openProfile);
                        View sections = activity.findViewById(R.id.openSections);
                        int[] profilePosition = new int[2], sectionsPosition = new int[2];
                        profile.getLocationOnScreen(profilePosition);
                        sections.getLocationOnScreen(sectionsPosition);
                        assertTrue("Sections must be closer to the right edge than the profile",
                            sectionsPosition[0] > profilePosition[0]);
                        assertTrue(sections.performClick());
                    } else if (navigation instanceof NavigationRailView) {
                        View last = navigation.findViewById(R.id.navigation_notification);
                        android.graphics.Rect visible = new android.graphics.Rect();
                        assertTrue(last.getGlobalVisibleRect(visible));
                        assertEquals("Every rail destination must fit", last.getHeight(), visible.height());
                    }
                });
                if (compact[0]) {
                    androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText(R.string.title_heart))
                        .inRoot(androidx.test.espresso.matcher.RootMatchers.isPlatformPopup())
                        .perform(androidx.test.espresso.action.ViewActions.click());
                    scenario.onActivity(activity -> assertEquals(R.id.heart_overview,
                        androidx.navigation.Navigation.findNavController(activity,
                            R.id.nav_host_fragment_activity_main).getCurrentDestination().getId()));
                }
            } finally {
                scenario.onActivity(activity -> activity.setRequestedOrientation(
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            }
        } finally {
            field.set(null, original);
        }
    }

    @Test public void landscapeActionsShareRowAndHaveGapAtLargeScale() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Context base = InstrumentationRegistry.getInstrumentation().getTargetContext();
            Configuration config = new Configuration(base.getResources().getConfiguration());
            config.orientation = Configuration.ORIENTATION_LANDSCAPE;
            config.screenWidthDp = 640;
            config.screenHeightDp = 280;
            config.fontScale = 1.5f;
            Context context = new ContextThemeWrapper(base.createConfigurationContext(config), R.style.Theme_MyHealth);
            int[] layouts = {R.layout.fragment_heart_diary, R.layout.fragment_weight_diary,
                R.layout.fragment_activity_diary};
            int[] periods = {R.id.diaryDateRange, R.id.diaryDateRange, R.id.activityDiaryPeriod};
            int[] exports = {R.id.exportPdfButton, R.id.exportWeightPdf, R.id.exportActivityPdf};
            for (int i = 0; i < layouts.length; i++) {
                View root = LayoutInflater.from(context).inflate(layouts[i], null);
                View period = root.findViewById(periods[i]);
                View export = root.findViewById(exports[i]);
                assertSame(period.getParent(), export.getParent());
                assertEquals(LinearLayout.HORIZONTAL, ((LinearLayout) period.getParent()).getOrientation());
                assertTrue(((LinearLayout.LayoutParams) export.getLayoutParams()).getMarginStart() > 0);
                int width = (int) (640 * context.getResources().getDisplayMetrics().density);
                int height = (int) (280 * context.getResources().getDisplayMetrics().density);
                root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, width, height);
                assertEquals(period.getTop(), export.getTop());
                assertTrue(export.getLeft() > period.getRight());
                int listId = i == 0 ? R.id.heartDiaryRecyclerView : i == 1
                    ? R.id.weightDiaryRecyclerView : R.id.activityDiaryList;
                assertTrue("The diary must retain space for entries", root.findViewById(listId).getHeight() > height / 3);
            }
        });
    }
}
