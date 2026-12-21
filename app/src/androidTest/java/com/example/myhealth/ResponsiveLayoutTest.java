package com.example.myhealth;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;

import androidx.appcompat.view.ContextThemeWrapper;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.myhealth.ui.registration.RegisterActivity;
import com.google.android.material.button.MaterialButton;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

import static org.junit.Assert.*;

/** Inflate real layouts at narrow, landscape and tablet sizes, without API fixtures. */
@RunWith(AndroidJUnit4.class)
public class ResponsiveLayoutTest {
    @org.junit.Rule public final androidx.compose.ui.test.junit4.ComposeTestRule compose = FoodCatalogComposeActions.rule();
    private static final int[] LAYOUTS = {
            R.layout.activity_login, R.layout.activity_registration, R.layout.my_profile,
            R.layout.edit_profile, R.layout.fragment_activity, R.layout.fragment_heart,
            R.layout.fragment_notification, R.layout.fragment_heart_diary,
            R.layout.add_excersise_diary, R.layout.new_custom_exercise, R.layout.card_exercise,
            R.layout.add_ls_diary, R.layout.card_ls, R.layout.item_exercise,
            R.layout.item_ls, R.layout.item_heart_parameter
    };

    @Test
    public void layoutsFitNarrowLandscapeAndTabletWithLargeText() {
        try (ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class)) {
            scenario.onActivity(activity -> {
                for (boolean dark : new boolean[]{false, true}) {
                    for (int[] size : new int[][]{{320, 568}, {640, 360}, {568, 240}, {800, 1024}}) {
                        Context context = themed(activity, dark, size[0], size[1], 1.3f);
                        for (int layout : LAYOUTS) {
                            FrameLayout host = inflate(context, layout, size[0], size[1]);
                            checkControls(host, host, context.getResources().getResourceEntryName(layout));
                        }
                    }
                }
            });
        }
    }

    @Test
    public void profileValuesAreReadOnlyAndPaletteHasReadableContrast() {
        try (ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class)) {
            scenario.onActivity(activity -> {
                if (android.os.Build.VERSION.SDK_INT >= 27) {
                    boolean light = (activity.getResources().getConfiguration().uiMode
                            & Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES;
                    assertEquals(light, androidx.core.view.WindowCompat.getInsetsController(
                            activity.getWindow(), activity.getWindow().getDecorView()).isAppearanceLightNavigationBars());
                }
                for (boolean dark : new boolean[]{false, true}) {
                    Context context = themed(activity, dark, 360, 800, 1f);
                    View profile = inflate(context, R.layout.my_profile, 360, 800);
                    for (int id : new int[]{R.id.profileName, R.id.dateOfBirthProfile,
                            R.id.weightProfile, R.id.ProfileEmailAddress}) {
                        assertFalse(profile.findViewById(id).isFocusable());
                    }
                    assertContrast(context, R.color.app_text, R.color.app_surface);
                    assertContrast(context, R.color.app_text_secondary, R.color.app_background);
                    assertContrast(context, R.color.app_on_action, R.color.food_action);
                }
            });
        }
    }

    @Test
    public void renderScreensForVisualReview() {
        try (ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class)) {
            scenario.onActivity(activity -> {
                File directory = new File(activity.getCacheDir(), "ui-review");
                assertTrue(directory.isDirectory() || directory.mkdirs());
                for (boolean dark : new boolean[]{false, true}) {
                    Context context = themed(activity, dark, 360, 800, 1f);
                    for (int layout : LAYOUTS) {
                        FrameLayout host = inflate(context, layout, 360, 800);
                        Bitmap bitmap = Bitmap.createBitmap(host.getWidth(), host.getHeight(), Bitmap.Config.ARGB_8888);
                        Canvas canvas = new Canvas(bitmap);
                        canvas.drawColor(ContextCompat.getColor(context, R.color.app_background));
                        host.draw(canvas);
                        String name = context.getResources().getResourceEntryName(layout);
                        File file = new File(directory, name + (dark ? "-dark.png" : "-light.png"));
                        try (FileOutputStream output = new FileOutputStream(file)) {
                            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
                        } catch (Exception e) { throw new AssertionError(e); }
                        bitmap.recycle();
                    }
                }
            });
        }
    }

    @Test
    public void bottomNavigationKeepsContentAboveTheBarAndBackWorks() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            for (int destination : new int[]{R.id.navigation_diary, R.id.navigation_activity,
                    R.id.navigation_notification, R.id.navigation_heart}) {
                MainShellActions.select(compose, destination);
                MainShellActions.selected(compose, destination);
                scenario.onActivity(activity -> {
                    androidx.navigation.NavDestination current = androidx.navigation.Navigation.findNavController(
                        activity, R.id.nav_host_fragment_activity_main).getCurrentDestination();
                    while (current != null && current.getId() != destination) current = current.getParent();
                    assertNotNull("Active screen must belong to the selected tab", current);
                });
            }
            MainShellActions.contentAboveBar(compose);
            scenario.onActivity(activity -> {
                androidx.navigation.NavController controller = androidx.navigation.Navigation.findNavController(activity, R.id.nav_host_fragment_activity_main);
                controller.navigate(R.id.fragment_heart_diary);
                assertTrue(activity.onSupportNavigateUp());
                assertEquals(R.id.heart_overview, controller.getCurrentDestination().getId());
            });
            MainShellActions.selected(compose, R.id.navigation_heart);
        }
    }

    private static Context themed(Context context, boolean dark, int width, int height, float fontScale) {
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        config.screenWidthDp = width;
        config.screenHeightDp = height;
        config.smallestScreenWidthDp = Math.min(width, height);
        config.orientation = width > height ? Configuration.ORIENTATION_LANDSCAPE : Configuration.ORIENTATION_PORTRAIT;
        config.fontScale = fontScale;
        return new ContextThemeWrapper(context.createConfigurationContext(config), R.style.Theme_MyHealth);
    }

    private static FrameLayout inflate(Context context, int layout, int widthDp, int heightDp) {
        FrameLayout host = new FrameLayout(context);
        LayoutInflater.from(context).cloneInContext(context).inflate(layout, host, true);
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.round(widthDp * density), height = Math.round(heightDp * density);
        host.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        host.layout(0, 0, width, height);
        return host;
    }

    private static void checkControls(View view, ViewGroup host, String layout) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof MaterialButton || view instanceof ImageButton || view instanceof EditText) {
            Rect bounds = new Rect(0, 0, view.getWidth(), view.getHeight());
            host.offsetDescendantRectToMyCoords(view, bounds);
            assertTrue(layout + ": control clipped horizontally " + view.getId(),
                    bounds.left >= 0 && bounds.right <= host.getWidth());
            boolean scrollable = false;
            for (android.view.ViewParent parent = view.getParent(); parent != null; parent = parent.getParent()) {
                if (parent instanceof androidx.core.widget.NestedScrollView || parent instanceof android.widget.ScrollView) {
                    scrollable = true;
                    break;
                }
            }
            if (!scrollable) {
                assertTrue(layout + ": control clipped vertically " + view.getId(),
                        bounds.top >= 0 && bounds.bottom <= host.getHeight());
            }
            if (view instanceof MaterialButton || view instanceof ImageButton) {
                int minimum = Math.round(48 * view.getResources().getDisplayMetrics().density);
                assertTrue(layout + ": touch target too short", view.getHeight() >= minimum);
                assertTrue(layout + ": touch target too narrow", view.getWidth() >= minimum);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) checkControls(group.getChildAt(i), host, layout);
        }
    }

    private static void assertContrast(Context context, int foreground, int background) {
        assertTrue("Text contrast must be at least 4.5:1", ColorUtils.calculateContrast(
                ContextCompat.getColor(context, foreground), ContextCompat.getColor(context, background)) >= 4.5);
    }
}
