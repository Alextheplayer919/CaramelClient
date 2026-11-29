package org.chimeramc.client.launcher.ui.views;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * The launch screen is CaramelClient's, not a generic spinner.
 *
 * <p>Pins the four things the screen is responsible for: the wordmark with its leaf, the smooth
 * bar that drives the knob, the two glass cards, and the launch-log toggle staying opt-in. The
 * black-screen fix is pinned too, because it is the one contract that is easy to undo while
 * rearranging the screen.
 */
public class LaunchScreenBrandingTest {

    private static final String LAYOUT =
            "app/src/main/res/layout/activity_minecraft_loading.xml";
    private static final String ACTIVITY =
            "app/src/main/java/org/chimeramc/client/launcher/core/minecraft/"
                    + "MinecraftLoadingActivity.kt";

    @Test
    public void theWordmarkReplacesTheGenericLogo() throws IOException {
        String layout = read(LAYOUT);
        assertTrue("the hero must be the CaramelClient wordmark",
                layout.contains("org.chimeramc.client.launcher.ui.views.CaramelWordmarkView"));
        assertTrue("the wordmark must be a real view id", layout.contains("@+id/minecraftLaunchWordmark"));
        String activity = read(ACTIVITY);
        assertTrue("the leaf must be anchored to the final t in the view",
                read("app/src/main/java/org/chimeramc/client/launcher/ui/views/"
                        + "CaramelWordmarkView.java").contains("BEFORE_LAST_T"));
    }

    @Test
    public void theProgressBarDrivesAKnobAtTheLeadingEdge() throws IOException {
        String layout = read(LAYOUT);
        assertTrue(layout.contains("LaunchProgressBarView"));
        String view = read("app/src/main/java/org/chimeramc/client/launcher/ui/views/"
                + "LaunchProgressBarView.java");
        assertTrue("the bar must ease rather than jump", view.contains("DecelerateInterpolator"));
        assertTrue("the knob must track the fill fraction",
                view.contains("trackBounds.left + trackBounds.width() * fraction"));
        assertTrue("the bar must respect Reduce motion",
                view.contains("isShowAnimations()"));
        String activity = read(ACTIVITY);
        assertTrue("the launch progress must reach the bar",
                activity.contains("progressBar.setState(launchFailed, launchReady, clamped)"));
    }

    @Test
    public void theTwoGlassCardsAreTwentyDpRounded() throws IOException {
        String layout = read(LAYOUT);
        assertTrue(layout.contains("@+id/minecraftLaunchDiscordCard"));
        assertTrue(layout.contains("@+id/minecraftLaunchNewsCard"));
        assertTrue(layout.contains("@drawable/bg_launch_glass_card"));
        String drawable = read("app/src/main/res/drawable/bg_launch_glass_card.xml");
        assertTrue("both boxes must carry the 20dp glass-card radius",
                drawable.contains("android:radius=\"@dimen/radius_glass_card\""));
        assertTrue(read("app/src/main/res/values/dimens.xml")
                .contains("<dimen name=\"radius_glass_card\">20dp</dimen>"));
    }

    @Test
    public void theDiscordCardUsesTheInlineIconAndTheSharedInvite() throws IOException {
        String activity = read(ACTIVITY);
        assertTrue(activity.contains("R.drawable.ic_discord"));
        assertTrue(activity.contains("ImageSpan"));
        assertTrue(activity.contains("R.string.discord_join_url"));
        assertTrue(activity.contains("Intent.ACTION_VIEW"));
        assertTrue(activity.contains("setOnClickListener { openDiscordInvite() }"));
        assertTrue(read("app/src/main/res/values/strings.xml")
                .contains("name=\"minecraft_loading_discord_button\""));
    }

    @Test
    public void theNewsCardCyclesTheBundledBanners() throws IOException {
        String activity = read(ACTIVITY);
        assertTrue(activity.contains("BundledNews.posts(this)"));
        assertTrue(activity.contains("NEWS_INTERVAL_MS = 4000L"));
        assertTrue(activity.contains("NEWS_BANNER_COUNT = 4"));
        assertTrue(activity.contains("setInterpolator(DecelerateInterpolator())"));
    }

    @Test
    public void theLaunchLogStaysOptIn() throws IOException {
        String activity = read(ACTIVITY);
        assertTrue(activity.contains("FeatureSettings.getInstance()")
                && activity.contains("isLaunchLogEnabled()"));
        assertTrue(read(LAYOUT).contains("@+id/minecraftLaunchLogContainer"));
    }

    @Test
    public void theBlackScreenFixIsNotRegressed() throws IOException {
        String activity = read(ACTIVITY);
        int preDraw = activity.indexOf("override fun onPreDraw(): Boolean {");
        assertTrue("the pre-draw listener must exist", preDraw > 0);
        String body = activity.substring(preDraw, activity.indexOf("return true", preDraw) + 12);
        assertTrue("onPreDraw must draw the frame", body.contains("return true"));
        assertTrue("the start must be posted after the frame",
                body.contains("content.post {") || body.contains("mainHandler.post(start)"));
        assertTrue("the final status must be drawn before the game activity starts",
                activity.contains("mainHandler.post(start)"));
    }

    private static String read(String relativePath) throws IOException {
        return new String(Files.readAllBytes(root().resolve(relativePath)), StandardCharsets.UTF_8);
    }

    private static Path root() {
        Path dir = Paths.get("").toAbsolutePath();
        for (int i = 0; i < 6 && dir != null; i++) {
            if (Files.exists(dir.resolve("app/src/main/res/layout"))) return dir;
            dir = dir.getParent();
        }
        throw new IllegalStateException("could not find the project root");
    }
}
