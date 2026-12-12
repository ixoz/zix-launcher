package dev.plainhome;

import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;

public final class ScreenLock extends DeviceAdminReceiver {
    static ComponentName component(Context context) {
        return new ComponentName(context, ScreenLock.class);
    }

    static boolean isActive(Context context) {
        DevicePolicyManager policy = context.getSystemService(DevicePolicyManager.class);
        return policy != null && policy.isAdminActive(component(context));
    }
}
