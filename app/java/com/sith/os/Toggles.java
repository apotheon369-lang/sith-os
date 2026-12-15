package com.sith.os;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.telephony.TelephonyManager;

/** Backend for Control Center switches, volume, and brightness. */
final class Toggles {
    static final String[] ALL = {
        "torch", "wifi", "bluetooth", "data", "airplane",
        "sound", "dnd", "rotate", "location", "battery"
    };

    private static final String ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION";
    private static final String ACTION_ZEN_MODE_SETTINGS = "android.settings.ZEN_MODE_SETTINGS";
    private static final String SETTING_MOBILE_DATA = "mobile_data";
    private static final String SETTING_LOW_POWER = "low_power";
    private static final String SETTING_ZEN_MODE = "zen_mode";

    private final Context ctx;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final int minBright;
    private final int maxBright;

    private String torchCam;
    private boolean torchOn;
    private boolean torchUnavailable;
    private long lastWritePrompt;

    private volatile boolean watching;
    private boolean receiverRegistered;
    private boolean observerRegistered;
    private boolean torchRegistered;
    private boolean netRegistered;
    private Runnable onChange;

    private final Runnable fire = () -> {
        Runnable cb = onChange;
        if (watching && cb != null) cb.run();
    };

    private final Runnable batteryCheck = () -> {
        if (!watching) return;
        if (!batterySaverOn() && isCharging()) {
            toast("Battery saver is off while charging");
        }
        notifyChanged();
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            notifyChanged();
        }
    };

    private final ContentObserver observer = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) {
            notifyChanged();
        }
    };

    private final CameraManager.TorchCallback torchCb = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String cameraId, boolean enabled) {
            String target = findTorchCamera();
            if (target == null || target.equals(cameraId)) {
                torchCam = cameraId;
                torchOn = enabled;
                torchUnavailable = false;
                notifyChanged();
            }
        }

        @Override public void onTorchModeUnavailable(String cameraId) {
            String target = findTorchCamera();
            if (target != null && target.equals(cameraId)) {
                torchOn = false;
                torchUnavailable = true;
                notifyChanged();
            }
        }
    };

    private final ConnectivityManager.NetworkCallback netCb = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network network) { notifyChanged(); }
        @Override public void onLost(Network network) { notifyChanged(); }
        @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) { notifyChanged(); }
    };

    Toggles(Context c, Host h) {
        Context app = c.getApplicationContext();
        this.ctx = app != null ? app : c;
        this.host = h;
        int max = readSystemInt("config_screenBrightnessSettingMaximum", 255);
        if (max < 100) max = 255;
        int min = readSystemInt("config_screenBrightnessSettingMinimum", 1);
        if (min < 0 || min >= max / 2) min = 1;
        this.minBright = min;
        this.maxBright = max;
    }

    String name(String id) {
        if (id == null) return "";
        switch (id) {
            case "torch": return "Torch";
            case "wifi": return "Wi-Fi";
            case "bluetooth": return "Bluetooth";
            case "data": return "Mobile data";
            case "airplane": return "Airplane mode";
            case "sound": return "Sound";
            case "dnd": return "Do not disturb";
            case "rotate": return "Auto-rotate";
            case "location": return "Location";
            case "battery": return "Battery saver";
            default: return id;
        }
    }

    boolean on(String id) {
        if (id == null) return false;
        switch (id) {
            case "torch": return torchOn && !torchUnavailable;
            case "wifi": return wifiOn();
            case "bluetooth": return bluetoothOn();
            case "data": return dataOn();
            case "airplane": return airplaneOn();
            case "sound": return ringerMode() == AudioManager.RINGER_MODE_NORMAL;
            case "dnd": return dndOn();
            case "rotate": return rotateOn();
            case "location": return locationOn();
            case "battery": return batterySaverOn();
            default: return false;
        }
    }

    String state(String id) {
        if (id == null) return "";
        switch (id) {
            case "torch":
                if (torchUnavailable) return "In use";
                return torchOn ? "On" : "Off";
            case "wifi":
                return wifiState();
            case "bluetooth":
                return bluetoothState();
            case "data":
                return dataState();
            case "airplane":
                return airplaneOn() ? "On" : "Off";
            case "sound":
                int mode = ringerMode();
                if (mode == AudioManager.RINGER_MODE_VIBRATE) return "Vibrate";
                if (mode == AudioManager.RINGER_MODE_SILENT) return "Silent";
                return "Ring";
            case "dnd":
                return dndState();
            case "rotate":
                return rotateOn() ? "Auto" : "Locked";
            case "location":
                return locationOn() ? "On" : "Off";
            case "battery":
                return batteryState();
            default:
                return "";
        }
    }

    void toggle(String id) {
        if (id == null) return;
        switch (id) {
            case "torch": toggleTorch(); break;
            case "wifi": toggleWifi(); break;
            case "bluetooth": openWithFallback(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); break;
            case "data": toggleData(); break;
            case "airplane": openWithFallback(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS), new Intent(Settings.ACTION_WIRELESS_SETTINGS)); break;
            case "sound": toggleSound(); break;
            case "dnd": toggleDnd(); break;
            case "rotate": toggleRotate(); break;
            case "location": toggleLocation(); break;
            case "battery": toggleBattery(); break;
            default: break;
        }
    }

    void details(String id) {
        if (id == null) return;
        switch (id) {
            case "torch":
                toast(torchUnavailable ? "Camera is in use" : (torchOn ? "Torch is on" : "Torch is off"));
                break;
            case "wifi":
                openWithFallback(new Intent(Settings.ACTION_WIFI_SETTINGS));
                break;
            case "bluetooth":
                openWithFallback(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                break;
            case "data":
                if (Build.VERSION.SDK_INT >= 28) {
                    openWithFallback(new Intent(Settings.ACTION_DATA_USAGE_SETTINGS), new Intent(Settings.ACTION_WIRELESS_SETTINGS));
                } else {
                    openWithFallback(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
                }
                break;
            case "airplane":
                openWithFallback(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS), new Intent(Settings.ACTION_WIRELESS_SETTINGS));
                break;
            case "sound":
                openWithFallback(new Intent(Settings.ACTION_SOUND_SETTINGS));
                break;
            case "dnd":
                if (hasDndAccess()) {
                    openWithFallback(new Intent(ACTION_ZEN_MODE_SETTINGS), new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), new Intent(Settings.ACTION_SOUND_SETTINGS));
                } else {
                    openWithFallback(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), new Intent(Settings.ACTION_SOUND_SETTINGS));
                }
                break;
            case "rotate":
                openWithFallback(new Intent(Settings.ACTION_DISPLAY_SETTINGS));
                break;
            case "location":
                openWithFallback(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
                break;
            case "battery":
                openWithFallback(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), new Intent(Intent.ACTION_POWER_USAGE_SUMMARY));
                break;
            default:
                break;
        }
    }

    int volume() {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return 0;
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int min = Build.VERSION.SDK_INT >= 28 ? am.getStreamMinVolume(AudioManager.STREAM_MUSIC) : 0;
            if (max <= min) return 0;
            int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            return clamp(Math.round((cur - min) * 100f / (max - min)), 0, 100);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    void volume(int percent) {
        int p = clamp(percent, 0, 100);
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int min = Build.VERSION.SDK_INT >= 28 ? am.getStreamMinVolume(AudioManager.STREAM_MUSIC) : 0;
            if (max <= min) return;
            int target = min + Math.round(p * (max - min) / 100f);
            int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            if (target != cur) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
            }
        } catch (SecurityException e) {
            if (Build.VERSION.SDK_INT >= 29) {
                openWithFallback(new Intent(Settings.Panel.ACTION_VOLUME), new Intent(Settings.ACTION_SOUND_SETTINGS));
            } else {
                openWithFallback(new Intent(Settings.ACTION_SOUND_SETTINGS));
            }
        } catch (RuntimeException ignored) {}
    }

    int brightness() {
        int def = minBright + (maxBright - minBright) / 2;
        int cur = Settings.System.getInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, def);
        return clamp(Math.round((cur - minBright) * 100f / Math.max(1, maxBright - minBright)), 0, 100);
    }

    void brightness(int percent) {
        int p = clamp(percent, 0, 100);
        if (!Settings.System.canWrite(ctx)) {
            requestWriteSettings();
            return;
        }
        ContentResolver cr = ctx.getContentResolver();
        try {
            int mode = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            if (mode != Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            }
            int target = minBright + Math.round(p * (maxBright - minBright) / 100f);
            int cur = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, -1);
            if (target != cur) {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, target);
            }
        } catch (SecurityException | IllegalArgumentException e) {
            requestWriteSettings();
        }
    }

    void watch(Runnable changed) {
        if (watching) unwatch();
        if (changed == null) return;
        onChange = changed;
        watching = true;

        IntentFilter f = new IntentFilter();
        f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
        f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction(ACTION_VOLUME_CHANGED);
        f.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        f.addAction(NotificationManager.ACTION_NOTIFICATION_POLICY_ACCESS_GRANTED_CHANGED);
        f.addAction(LocationManager.MODE_CHANGED_ACTION);
        f.addAction(LocationManager.PROVIDERS_CHANGED_ACTION);
        f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
            } else {
                ctx.registerReceiver(receiver, f);
            }
            receiverRegistered = true;
        } catch (RuntimeException ignored) {}

        ContentResolver cr = ctx.getContentResolver();
        observerRegistered = false;
        observe(cr, Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION));
        observe(cr, Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS));
        observe(cr, Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE));
        observe(cr, Settings.Global.getUriFor(Settings.Global.WIFI_ON));
        observe(cr, Settings.Global.getUriFor(Settings.Global.BLUETOOTH_ON));
        observe(cr, Settings.Global.getUriFor(Settings.Global.AIRPLANE_MODE_ON));
        observe(cr, Settings.Global.getUriFor(SETTING_MOBILE_DATA));
        observe(cr, Settings.Global.getUriFor(SETTING_LOW_POWER));
        observe(cr, Settings.Global.getUriFor(SETTING_ZEN_MODE));
        observe(cr, locationModeUri());

        CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        if (cm != null) {
            try {
                cm.registerTorchCallback(torchCb, main);
                torchRegistered = true;
            } catch (RuntimeException ignored) {}
        }

        ConnectivityManager conn = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (conn != null) {
            try {
                conn.registerDefaultNetworkCallback(netCb);
                netRegistered = true;
            } catch (RuntimeException ignored) {}
        }
    }

    void unwatch() {
        watching = false;
        onChange = null;
        main.removeCallbacks(fire);
        main.removeCallbacks(batteryCheck);

        if (receiverRegistered) {
            receiverRegistered = false;
            try { ctx.unregisterReceiver(receiver); } catch (RuntimeException ignored) {}
        }
        if (observerRegistered) {
            observerRegistered = false;
            try { ctx.getContentResolver().unregisterContentObserver(observer); } catch (RuntimeException ignored) {}
        }
        if (torchRegistered) {
            torchRegistered = false;
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm != null) {
                try { cm.unregisterTorchCallback(torchCb); } catch (RuntimeException ignored) {}
            }
        }
        if (netRegistered) {
            netRegistered = false;
            ConnectivityManager conn = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (conn != null) {
                try { conn.unregisterNetworkCallback(netCb); } catch (RuntimeException ignored) {}
            }
        }
    }

    // --- Torch ---

    private String findTorchCamera() {
        if (torchCam != null) return torchCam;
        CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        if (cm == null) return null;
        String fallback = null;
        try {
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                Boolean flash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (flash == null || !flash) continue;
                Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    torchCam = id;
                    return id;
                }
                if (fallback == null) fallback = id;
            }
        } catch (CameraAccessException | RuntimeException ignored) {}
        torchCam = fallback;
        return fallback;
    }

    private void toggleTorch() {
        CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        String cam = findTorchCamera();
        if (cm == null || cam == null) {
            toast("No flashlight available");
            return;
        }
        boolean next = !torchOn;
        try {
            cm.setTorchMode(cam, next);
            torchOn = next;
            torchUnavailable = false;
            notifyChanged();
        } catch (CameraAccessException e) {
            int reason = e.getReason();
            if (reason == CameraAccessException.CAMERA_IN_USE || reason == CameraAccessException.MAX_CAMERAS_IN_USE) {
                toast("Camera is in use");
            } else {
                toast("Could not toggle torch");
            }
        } catch (RuntimeException e) {
            toast("Could not toggle torch");
        }
    }

    // --- Wi-Fi ---

    private boolean wifiGlobalOn() {
        return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.WIFI_ON, 0) != 0;
    }

    private boolean wifiOn() {
        WifiManager wm = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
        if (wm != null) {
            try {
                int s = wm.getWifiState();
                if (s != WifiManager.WIFI_STATE_UNKNOWN) {
                    return s == WifiManager.WIFI_STATE_ENABLED || s == WifiManager.WIFI_STATE_ENABLING;
                }
            } catch (RuntimeException ignored) {}
        }
        return wifiGlobalOn();
    }

    private String wifiState() {
        WifiManager wm = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
        if (wm != null) {
            try {
                int s = wm.getWifiState();
                if (s == WifiManager.WIFI_STATE_ENABLING) return "Turning on";
                if (s == WifiManager.WIFI_STATE_DISABLING) return "Turning off";
                if (s == WifiManager.WIFI_STATE_UNKNOWN) {
                    if (!wifiGlobalOn()) return "Off";
                } else if (s != WifiManager.WIFI_STATE_ENABLED) {
                    return "Off";
                }
            } catch (RuntimeException ignored) {
                if (!wifiGlobalOn()) return "Off";
            }
        } else if (!wifiGlobalOn()) {
            return "Off";
        }
        ConnectivityManager conn = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (conn != null) {
            try {
                Network net = conn.getActiveNetwork();
                NetworkCapabilities nc = net != null ? conn.getNetworkCapabilities(net) : null;
                if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    String ssid = readSsid(nc);
                    return ssid != null ? ssid : "Connected";
                }
            } catch (RuntimeException ignored) {}
        }
        return "On";
    }

    private String readSsid(NetworkCapabilities nc) {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Object info = nc.getTransportInfo();
                if (info instanceof WifiInfo) {
                    return cleanSsid(((WifiInfo) info).getSSID());
                }
            } catch (RuntimeException ignored) {}
        }
        return null;
    }

    private static String cleanSsid(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1);
        }
        if (s.isEmpty() || "<unknown ssid>".equalsIgnoreCase(s) || "0x".equalsIgnoreCase(s)) return null;
        return s;
    }

    private void toggleWifi() {
        if (Build.VERSION.SDK_INT >= 29) {
            openWithFallback(
                new Intent(Settings.Panel.ACTION_WIFI),
                new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY),
                new Intent(Settings.ACTION_WIFI_SETTINGS)
            );
        } else {
            openWithFallback(new Intent(Settings.ACTION_WIFI_SETTINGS));
        }
    }

    // --- Bluetooth ---

    private BluetoothAdapter bluetoothAdapter() {
        BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        return bm != null ? bm.getAdapter() : null;
    }

    private boolean bluetoothOn() {
        BluetoothAdapter ba = bluetoothAdapter();
        if (ba != null) {
            try {
                return ba.isEnabled();
            } catch (RuntimeException ignored) {}
        }
        return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.BLUETOOTH_ON, 0) != 0;
    }

    private String bluetoothState() {
        BluetoothAdapter ba = bluetoothAdapter();
        if (ba != null) {
            try {
                int s = ba.getState();
                if (s == BluetoothAdapter.STATE_TURNING_ON) return "Turning on";
                if (s == BluetoothAdapter.STATE_TURNING_OFF) return "Turning off";
                if (!ba.isEnabled()) return "Off";
                if (Build.VERSION.SDK_INT < 31 || hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) {
                    if (ba.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED
                            || ba.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED) {
                        return "Connected";
                    }
                }
                return "On";
            } catch (RuntimeException ignored) {}
        }
        return bluetoothOn() ? "On" : "Off";
    }

    // --- Mobile data & Airplane ---

    private boolean airplaneOn() {
        return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
    }

    @SuppressWarnings("deprecation")
    private boolean simAbsent() {
        TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
        if (tm == null) return false;
        try {
            int slots = Build.VERSION.SDK_INT >= 30 ? tm.getActiveModemCount() : tm.getPhoneCount();
            if (slots <= 0) return tm.getSimState() == TelephonyManager.SIM_STATE_ABSENT;
            for (int i = 0; i < slots; i++) {
                if (tm.getSimState(i) != TelephonyManager.SIM_STATE_ABSENT) return false;
            }
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean dataOn() {
        if (airplaneOn() || simAbsent()) return false;
        TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
        if (tm != null) {
            try {
                return tm.isDataEnabled();
            } catch (RuntimeException ignored) {}
        }
        return Settings.Global.getInt(ctx.getContentResolver(), SETTING_MOBILE_DATA, 0) != 0;
    }

    private String dataState() {
        if (airplaneOn()) return "Off";
        if (simAbsent()) return "No SIM";
        if (!dataOn()) return "Off";
        ConnectivityManager conn = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (conn != null) {
            try {
                Network net = conn.getActiveNetwork();
                NetworkCapabilities nc = net != null ? conn.getNetworkCapabilities(net) : null;
                if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    return "Connected";
                }
            } catch (RuntimeException ignored) {}
        }
        return "On";
    }

    private void toggleData() {
        Intent fallback = Build.VERSION.SDK_INT >= 28
            ? new Intent(Settings.ACTION_DATA_USAGE_SETTINGS)
            : new Intent(Settings.ACTION_WIRELESS_SETTINGS);
        if (Build.VERSION.SDK_INT >= 29) {
            openWithFallback(new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), fallback, new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        } else {
            openWithFallback(fallback, new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        }
    }

    // --- Sound & DND ---

    private int ringerMode() {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return AudioManager.RINGER_MODE_NORMAL;
        try {
            return am.getRingerMode();
        } catch (RuntimeException e) {
            return AudioManager.RINGER_MODE_NORMAL;
        }
    }

    private void toggleSound() {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        int cur = ringerMode();
        int next;
        if (cur == AudioManager.RINGER_MODE_NORMAL) {
            next = AudioManager.RINGER_MODE_VIBRATE;
        } else if (cur == AudioManager.RINGER_MODE_VIBRATE) {
            next = hasDndAccess() ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_NORMAL;
        } else {
            next = AudioManager.RINGER_MODE_NORMAL;
        }
        try {
            am.setRingerMode(next);
            notifyChanged();
        } catch (SecurityException e) {
            requestDndAccess();
        } catch (RuntimeException ignored) {}
    }

    private boolean hasDndAccess() {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm != null && nm.isNotificationPolicyAccessGranted();
    }

    private boolean dndOn() {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return false;
        try {
            int f = nm.getCurrentInterruptionFilter();
            return f != NotificationManager.INTERRUPTION_FILTER_ALL
                && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private String dndState() {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return "Off";
        try {
            switch (nm.getCurrentInterruptionFilter()) {
                case NotificationManager.INTERRUPTION_FILTER_PRIORITY: return "Priority";
                case NotificationManager.INTERRUPTION_FILTER_ALARMS: return "Alarms only";
                case NotificationManager.INTERRUPTION_FILTER_NONE: return "Total silence";
                default: return "Off";
            }
        } catch (RuntimeException e) {
            return "Off";
        }
    }

    private void toggleDnd() {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (!nm.isNotificationPolicyAccessGranted()) {
            requestDndAccess();
            return;
        }
        try {
            nm.setInterruptionFilter(dndOn()
                ? NotificationManager.INTERRUPTION_FILTER_ALL
                : NotificationManager.INTERRUPTION_FILTER_PRIORITY);
            notifyChanged();
        } catch (SecurityException e) {
            requestDndAccess();
        } catch (RuntimeException ignored) {}
    }

    // --- Auto-rotate ---

    private boolean rotateOn() {
        return Settings.System.getInt(ctx.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) != 0;
    }

    private void toggleRotate() {
        if (!Settings.System.canWrite(ctx)) {
            requestWriteSettings();
            return;
        }
        try {
            Settings.System.putInt(ctx.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, rotateOn() ? 0 : 1);
            notifyChanged();
        } catch (SecurityException | IllegalArgumentException e) {
            requestWriteSettings();
        }
    }

    // --- Location ---

    @SuppressWarnings("deprecation")
    private static Uri locationModeUri() {
        return Settings.Secure.getUriFor(Settings.Secure.LOCATION_MODE);
    }

    @SuppressWarnings("deprecation")
    private boolean locationOn() {
        LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        if (lm != null && Build.VERSION.SDK_INT >= 28) {
            try {
                return lm.isLocationEnabled();
            } catch (RuntimeException ignored) {}
        }
        return Settings.Secure.getInt(ctx.getContentResolver(), Settings.Secure.LOCATION_MODE, Settings.Secure.LOCATION_MODE_OFF)
            != Settings.Secure.LOCATION_MODE_OFF;
    }

    @SuppressWarnings("deprecation")
    private void toggleLocation() {
        if (hasWriteSecureSettings()) {
            boolean cur = locationOn();
            boolean next = !cur;
            int mode = next ? Settings.Secure.LOCATION_MODE_HIGH_ACCURACY : Settings.Secure.LOCATION_MODE_OFF;
            try {
                Settings.Secure.putInt(ctx.getContentResolver(), Settings.Secure.LOCATION_MODE, mode);
                if (locationOn() == next) {
                    notifyChanged();
                    return;
                }
            } catch (SecurityException | IllegalArgumentException ignored) {}
        }
        openWithFallback(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
    }

    // --- Battery saver ---

    private boolean batterySaverOn() {
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            try {
                return pm.isPowerSaveMode();
            } catch (RuntimeException ignored) {}
        }
        return Settings.Global.getInt(ctx.getContentResolver(), SETTING_LOW_POWER, 0) != 0;
    }

    private String batteryState() {
        boolean saver = batterySaverOn();
        int pct = batteryPercent();
        if (pct >= 0 && pct <= 100) {
            return (saver ? "On · " : "Off · ") + pct + "%";
        }
        return saver ? "On" : "Off";
    }

    private int batteryPercent() {
        BatteryManager bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
        if (bm == null) return -1;
        try {
            int p = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            return (p >= 0 && p <= 100) ? p : -1;
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private boolean isCharging() {
        BatteryManager bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
        if (bm == null) return false;
        try {
            return bm.isCharging();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void toggleBattery() {
        if (hasWriteSecureSettings()) {
            boolean cur = batterySaverOn();
            boolean next = !cur;
            try {
                if (Settings.Global.putInt(ctx.getContentResolver(), SETTING_LOW_POWER, next ? 1 : 0)) {
                    notifyChanged();
                    if (next && isCharging()) {
                        main.removeCallbacks(batteryCheck);
                        main.postDelayed(batteryCheck, 250);
                    }
                    return;
                }
            } catch (SecurityException | IllegalArgumentException ignored) {}
        }
        openWithFallback(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), new Intent(Intent.ACTION_POWER_USAGE_SUMMARY));
    }

    // --- Helpers ---

    private boolean hasPermission(String perm) {
        try {
            return ctx.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean hasWriteSecureSettings() {
        return hasPermission(Manifest.permission.WRITE_SECURE_SETTINGS);
    }

    private void observe(ContentResolver cr, Uri uri) {
        if (uri == null) return;
        try {
            cr.registerContentObserver(uri, false, observer);
            observerRegistered = true;
        } catch (SecurityException | IllegalArgumentException ignored) {}
    }

    private void notifyChanged() {
        if (!watching) return;
        main.removeCallbacks(fire);
        main.post(fire);
    }

    private void requestWriteSettings() {
        long now = SystemClock.uptimeMillis();
        if (now - lastWritePrompt < 2000L) return;
        lastWritePrompt = now;
        toast("Allow modifying system settings");
        Intent specific = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.getPackageName()));
        openWithFallback(specific, new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS));
    }

    private void requestDndAccess() {
        toast("Allow Do not disturb access");
        openWithFallback(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), new Intent(Settings.ACTION_SOUND_SETTINGS));
    }

    private void openWithFallback(Intent... intents) {
        if (intents == null || intents.length == 0) return;
        Activity a = host != null ? host.activity() : null;
        for (int i = 0; i < intents.length - 1; i++) {
            Intent it = intents[i];
            if (it == null) continue;
            try {
                if (a != null) {
                    a.startActivity(it);
                } else {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(it);
                }
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {}
        }
        Intent last = intents[intents.length - 1];
        if (last == null) return;
        if (host != null) {
            host.start(last);
        } else {
            try {
                last.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(last);
            } catch (ActivityNotFoundException | SecurityException ignored) {}
        }
    }

    private void toast(String msg) {
        if (host != null && msg != null) host.toast(msg);
    }

    private static int readSystemInt(String name, int fallback) {
        try {
            Resources r = Resources.getSystem();
            int id = r.getIdentifier(name, "integer", "android");
            if (id != 0) return r.getInteger(id);
        } catch (RuntimeException ignored) {}
        return fallback;
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
