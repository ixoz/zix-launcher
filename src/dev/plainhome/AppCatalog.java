package dev.plainhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.pm.LauncherApps;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherUserInfo;
import android.os.Build;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class AppCatalog {

    static final class Entry {
        final ComponentName component;
        final String label;
        final UserHandle user;
        private final ResolveInfo personalActivity;
        private final LauncherActivityInfo profileActivity;

        Entry(LauncherActivityInfo info) {
            profileActivity = info;
            personalActivity = null;
            component = info.getComponentName();
            label = info.getLabel().toString();
            user = info.getUser();
        }

        Entry(ResolveInfo info, Context context) {
            personalActivity = info;
            profileActivity = null;
            user = Process.myUserHandle();
            component = new ComponentName(info.activityInfo.packageName, info.activityInfo.name);
            label = info.loadLabel(context.getPackageManager()).toString();
        }

        android.graphics.drawable.Drawable icon(Context context) {
            return profileActivity == null ? personalActivity.loadIcon(context.getPackageManager())
                : profileActivity.getIcon(context.getResources().getDisplayMetrics().densityDpi);
        }

        Intent launchIntent() {
            return Intent.makeMainActivity(component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        }
    }

    static List<Entry> apps(Context context) {
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<Entry> apps = new ArrayList<>();
        for (ResolveInfo info : context.getPackageManager().queryIntentActivities(query, 0)) {
            if (!context.getPackageName().equals(info.activityInfo.packageName)) {
                apps.add(new Entry(info, context));
            }
        }
        sort(apps);
        return apps;
    }

    static final class WorkApps {
        boolean present;
        boolean paused;
        final List<Entry> entries = new ArrayList<>();
    }

    static WorkApps workApps(Context context) {
        WorkApps work = new WorkApps();
        LauncherApps launcher = context.getSystemService(LauncherApps.class);
        UserManager users = context.getSystemService(UserManager.class);
        for (UserHandle user : launcher.getProfiles()) {
            if (user.equals(Process.myUserHandle())) continue;
            try {
                if (Build.VERSION.SDK_INT >= 35) {
                    LauncherUserInfo info = launcher.getLauncherUserInfo(user);
                    if (info == null || !UserManager.USER_TYPE_PROFILE_MANAGED.equals(info.getUserType())) continue;
                } else {
                    // Older launcher APIs expose profile badging, but not the user type.
                    String probe = context.getString(R.string.app_name);
                    if (probe.contentEquals(context.getPackageManager().getUserBadgedLabel(probe, user))) continue;
                }
                work.present = true;
                if (users.isQuietModeEnabled(user)) {
                    work.paused = true;
                    continue;
                }
                for (LauncherActivityInfo activity : launcher.getActivityList(null, user)) {
                    if (!context.getPackageName().equals(activity.getComponentName().getPackageName()))
                        work.entries.add(new Entry(activity));
                }
            } catch (SecurityException | IllegalStateException unavailable) {
                // A profile may be locked or removed during enumeration.
            }
        }
        sort(work.entries);
        return work;
    }

    private static void sort(List<Entry> apps) {
        Collator alphabet = Collator.getInstance();
        apps.sort(Comparator.comparing((Entry app) -> app.label, alphabet)
            .thenComparing(app -> app.component.flattenToString()));
    }
}
