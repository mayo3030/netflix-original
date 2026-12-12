package com.minaflix.updatable;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;

/** One user action opens an official Netflix URI. No credentials or embedded playback. */
final class Playback {
    private static final String TAB_SESSION = "android.support.customtabs.extra.SESSION";
    private static final String TAB_COLOR = "android.support.customtabs.extra.TOOLBAR_COLOR";
    private final Activity host;

    Playback(Activity host) { this.host = host; }

    private boolean launch(Intent intent) {
        try {
            host.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    Routes.Result open(String id, boolean direct) {
        return Routes.open(id, direct, false, (url, pkg, adjacent) ->
            pkg == null ? browser(url) :
                launch(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)));
    }

    boolean web(String id, boolean direct) {
        return browser(direct ? Routes.watch(id) : Routes.title(id));
    }

    private boolean browser(String url) {
        // Use the system's default browser if available, even if the Netflix app
        // has claimed the title link. The generic URI is only resolved, never loaded.
        Intent target = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
        Bundle tab = new Bundle();
        tab.putBinder(TAB_SESSION, null);
        tab.putInt(TAB_COLOR, 0xff101018);
        target.putExtras(tab);
        Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org/"))
                .addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            ResolveInfo info = host.getPackageManager().resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY);
            if (info != null && info.activityInfo != null && info.activityInfo.exported) {
                String pkg = info.activityInfo.packageName;
                if (pkg != null && !pkg.equals("android") && !pkg.equals(Routes.APP)
                        && launch(new Intent(target).setPackage(pkg))) return true;
            }
        } catch (SecurityException ignored) { }
        return launch(target);
    }

    boolean pictureInPictureSettings() {
        Uri netflix = Uri.fromParts("package", Routes.APP, null);
        String pip = "android.settings.PICTURE_IN_PICTURE_SETTINGS";
        return launch(new Intent(pip, netflix)) || launch(new Intent(pip))
                || launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, netflix));
    }
}
