/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2026
 *
 * Licensed under the GNU GPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

package com.radolyn.ayugram.utils.fcm;

import android.Manifest;
import android.app.Application;
import android.content.AttributionSource;
import android.content.BroadcastReceiver;
import android.content.ComponentCallbacks;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextParams;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.IntentSender;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.database.DatabaseErrorHandler;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.RequiresPermission;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.IntConsumer;

public class AyuApplication extends Application {
    private final Application app;

    public AyuApplication(Application app) {
        this.app = app;
    }

    @RequiresApi(Build.VERSION_CODES.P)
    public static String getProcessName() {
        return Application.getProcessName();
    }

    @Override
    @SuppressWarnings("MissingSuperCall")
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        app.onConfigurationChanged(newConfig);
    }

    @Override
    @SuppressWarnings("MissingSuperCall")
    public void onCreate() {
        app.onCreate();
    }

    @Override
    @SuppressWarnings("MissingSuperCall")
    public void onLowMemory() {
        app.onLowMemory();
    }

    @Override
    @SuppressWarnings("MissingSuperCall")
    public void onTerminate() {
        app.onTerminate();
    }

    @Override
    @SuppressWarnings("MissingSuperCall")
    public void onTrimMemory(int level) {
        app.onTrimMemory(level);
    }

    @Override
    public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback) {
        app.registerActivityLifecycleCallbacks(callback);
    }

    @Override
    public void registerComponentCallbacks(ComponentCallbacks callback) {
        app.registerComponentCallbacks(callback);
    }

    @Override
    public void registerOnProvideAssistDataListener(OnProvideAssistDataListener callback) {
        app.registerOnProvideAssistDataListener(callback);
    }

    @Override
    public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback) {
        app.unregisterActivityLifecycleCallbacks(callback);
    }

    @Override
    public void unregisterComponentCallbacks(ComponentCallbacks callback) {
        app.unregisterComponentCallbacks(callback);
    }

    @Override
    public void unregisterOnProvideAssistDataListener(OnProvideAssistDataListener callback) {
        app.unregisterOnProvideAssistDataListener(callback);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @Override
    public boolean bindIsolatedService(Intent service, int flags, String instanceName, Executor executor, ServiceConnection conn) {
        return app.bindIsolatedService(service, flags, instanceName, executor, conn);
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Override
    public boolean bindService(@NonNull Intent service, @NonNull BindServiceFlags flags, @NonNull Executor executor, @NonNull ServiceConnection conn) {
        return app.bindService(service, flags, executor, conn);
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Override
    public boolean bindService(@NonNull Intent service, @NonNull ServiceConnection conn, @NonNull BindServiceFlags flags) {
        return app.bindService(service, conn, flags);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @Override
    public boolean bindService(Intent service, int flags, Executor executor, ServiceConnection conn) {
        return app.bindService(service, flags, executor, conn);
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Override
    public boolean bindServiceAsUser(Intent service, ServiceConnection conn, @NonNull BindServiceFlags flags, UserHandle user) {
        return app.bindServiceAsUser(service, conn, flags, user);
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @Override
    public boolean bindServiceAsUser(Intent service, ServiceConnection conn, int flags, UserHandle user) {
        return app.bindServiceAsUser(service, conn, flags, user);
    }

    @Override
    public int checkCallingOrSelfPermission(String permission) {
        return app.checkCallingOrSelfPermission(permission);
    }

    @Override
    public int checkCallingOrSelfUriPermission(Uri uri, int modeFlags) {
        return app.checkCallingOrSelfUriPermission(uri, modeFlags);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @NonNull
    @Override
    public int[] checkCallingOrSelfUriPermissions(@NonNull List<Uri> uris, int modeFlags) {
        return app.checkCallingOrSelfUriPermissions(uris, modeFlags);
    }

    @Override
    public int checkCallingPermission(String permission) {
        return app.checkCallingPermission(permission);
    }

    @Override
    public int checkCallingUriPermission(Uri uri, int modeFlags) {
        return app.checkCallingUriPermission(uri, modeFlags);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @NonNull
    @Override
    public int[] checkCallingUriPermissions(@NonNull List<Uri> uris, int modeFlags) {
        return app.checkCallingUriPermissions(uris, modeFlags);
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @Override
    public int checkContentUriPermissionFull(@NonNull Uri uri, int pid, int uid, int modeFlags) {
        return app.checkContentUriPermissionFull(uri, pid, uid, modeFlags);
    }

    @Override
    public int checkPermission(String permission, int pid, int uid) {
        return app.checkPermission(permission, pid, uid);
    }

    @RequiresApi(Build.VERSION_CODES.M)
    @Override
    public int checkSelfPermission(String permission) {
        return app.checkSelfPermission(permission);
    }

    @Override
    public int checkUriPermission(Uri uri, int pid, int uid, int modeFlags) {
        return app.checkUriPermission(uri, pid, uid, modeFlags);
    }

    @Override
    public int checkUriPermission(@Nullable Uri uri, @Nullable String readPermission, @Nullable String writePermission, int pid, int uid, int modeFlags) {
        return app.checkUriPermission(uri, readPermission, writePermission, pid, uid, modeFlags);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @NonNull
    @Override
    public int[] checkUriPermissions(@NonNull List<Uri> uris, int pid, int uid, int modeFlags) {
        return app.checkUriPermissions(uris, pid, uid, modeFlags);
    }

    @Deprecated
    @Override
    public void clearWallpaper() throws IOException {
        app.clearWallpaper();
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @NonNull
    @Override
    public Context createAttributionContext(@Nullable String attributionTag) {
        return app.createAttributionContext(attributionTag);
    }

    @Override
    public Context createConfigurationContext(Configuration overrideConfiguration) {
        return app.createConfigurationContext(overrideConfiguration);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @NonNull
    @Override
    public Context createContext(@NonNull ContextParams contextParams) {
        return app.createContext(contextParams);
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @Override
    public Context createContextForSplit(String splitName) throws PackageManager.NameNotFoundException {
        return app.createContextForSplit(splitName);
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @NonNull
    @Override
    public Context createDeviceContext(int deviceId) {
        return app.createDeviceContext(deviceId);
    }

    @RequiresApi(Build.VERSION_CODES.N)
    @Override
    public Context createDeviceProtectedStorageContext() {
        return app.createDeviceProtectedStorageContext();
    }

    @Override
    public Context createDisplayContext(Display display) {
        return app.createDisplayContext(display);
    }

    @Override
    public Context createPackageContext(String packageName, int flags) throws PackageManager.NameNotFoundException {
        return app.createPackageContext(packageName, flags);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @NonNull
    @Override
    public Context createWindowContext(@NonNull Display display, int type, @Nullable Bundle options) {
        return app.createWindowContext(display, type, options);
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @NonNull
    @Override
    public Context createWindowContext(int type, @Nullable Bundle options) {
        return app.createWindowContext(type, options);
    }

    @Override
    public String[] databaseList() {
        return app.databaseList();
    }

    @Override
    public boolean deleteDatabase(String name) {
        return app.deleteDatabase(name);
    }

    @Override
    public boolean deleteFile(String name) {
        return app.deleteFile(name);
    }

    @RequiresApi(Build.VERSION_CODES.N)
    @Override
    public boolean deleteSharedPreferences(String name) {
        return app.deleteSharedPreferences(name);
    }

    @Override
    public void enforceCallingOrSelfPermission(String permission, @Nullable String message) {
        app.enforceCallingOrSelfPermission(permission, message);
    }

    @Override
    public void enforceCallingOrSelfUriPermission(Uri uri, int modeFlags, String message) {
        app.enforceCallingOrSelfUriPermission(uri, modeFlags, message);
    }

    @Override
    public void enforceCallingPermission(String permission, @Nullable String message) {
        app.enforceCallingPermission(permission, message);
    }

    @Override
    public void enforceCallingUriPermission(Uri uri, int modeFlags, String message) {
        app.enforceCallingUriPermission(uri, modeFlags, message);
    }

    @Override
    public void enforcePermission(String permission, int pid, int uid, @Nullable String message) {
        app.enforcePermission(permission, pid, uid, message);
    }

    @Override
    public void enforceUriPermission(Uri uri, int pid, int uid, int modeFlags, String message) {
        app.enforceUriPermission(uri, pid, uid, modeFlags, message);
    }

    @Override
    public void enforceUriPermission(@Nullable Uri uri, @Nullable String readPermission, @Nullable String writePermission, int pid, int uid, int modeFlags, @Nullable String message) {
        app.enforceUriPermission(uri, readPermission, writePermission, pid, uid, modeFlags, message);
    }

    @Override
    public String[] fileList() {
        return app.fileList();
    }

    @Override
    public Context getApplicationContext() {
        return app.getApplicationContext();
    }

    @Override
    public ApplicationInfo getApplicationInfo() {
        return app.getApplicationInfo();
    }

    @Override
    public AssetManager getAssets() {
        return app.getAssets();
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @NonNull
    @Override
    public AttributionSource getAttributionSource() {
        return app.getAttributionSource();
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @Nullable
    @Override
    public String getAttributionTag() {
        return app.getAttributionTag();
    }

    @Override
    public Context getBaseContext() {
        return app.getBaseContext();
    }

    @Override
    public File getCacheDir() {
        return app.getCacheDir();
    }

    @Override
    public ClassLoader getClassLoader() {
        return app.getClassLoader();
    }

    @Override
    public File getCodeCacheDir() {
        return app.getCodeCacheDir();
    }

    @Override
    public ContentResolver getContentResolver() {
        return app.getContentResolver();
    }

    @RequiresApi(Build.VERSION_CODES.N)
    @Override
    public File getDataDir() {
        return app.getDataDir();
    }

    @Override
    public File getDatabasePath(String name) {
        return app.getDatabasePath(name);
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Override
    public int getDeviceId() {
        return app.getDeviceId();
    }

    @Override
    public File getDir(String name, int mode) {
        return app.getDir(name, mode);
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @Nullable
    @Override
    public Display getDisplay() {
        return app.getDisplay();
    }

    @Nullable
    @Override
    public File getExternalCacheDir() {
        return app.getExternalCacheDir();
    }

    @Override
    public File[] getExternalCacheDirs() {
        return app.getExternalCacheDirs();
    }

    @Nullable
    @Override
    public File getExternalFilesDir(@Nullable String type) {
        return app.getExternalFilesDir(type);
    }

    @Override
    public File[] getExternalFilesDirs(String type) {
        return app.getExternalFilesDirs(type);
    }

    @Override
    public File[] getExternalMediaDirs() {
        return app.getExternalMediaDirs();
    }

    @Override
    public File getFileStreamPath(String name) {
        return app.getFileStreamPath(name);
    }

    @Override
    public File getFilesDir() {
        return app.getFilesDir();
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @Override
    public Executor getMainExecutor() {
        return app.getMainExecutor();
    }

    @Override
    public Looper getMainLooper() {
        return app.getMainLooper();
    }

    @Override
    public File getNoBackupFilesDir() {
        return app.getNoBackupFilesDir();
    }

    @Override
    public File getObbDir() {
        return app.getObbDir();
    }

    @Override
    public File[] getObbDirs() {
        return app.getObbDirs();
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @Override
    public String getOpPackageName() {
        return app.getOpPackageName();
    }

    @Override
    public String getPackageCodePath() {
        return app.getPackageCodePath();
    }

    @Override
    public PackageManager getPackageManager() {
        return app.getPackageManager();
    }

    @Override
    public String getPackageName() {
        return "org.telegram.messenger.web";
    }

    @Override
    public String getPackageResourcePath() {
        return app.getPackageResourcePath();
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @Nullable
    @Override
    public ContextParams getParams() {
        return app.getParams();
    }

    @Override
    public Resources getResources() {
        return app.getResources();
    }

    @Override
    public SharedPreferences getSharedPreferences(String name, int mode) {
        return app.getSharedPreferences(name, mode);
    }

    @Override
    public Object getSystemService(String name) {
        return app.getSystemService(name);
    }

    @RequiresApi(Build.VERSION_CODES.M)
    @Override
    public String getSystemServiceName(Class<?> serviceClass) {
        return app.getSystemServiceName(serviceClass);
    }

    @Override
    public Resources.Theme getTheme() {
        return app.getTheme();
    }

    @Deprecated
    @Override
    public Drawable getWallpaper() {
        return app.getWallpaper();
    }

    @Deprecated
    @Override
    public int getWallpaperDesiredMinimumHeight() {
        return app.getWallpaperDesiredMinimumHeight();
    }

    @Deprecated
    @Override
    public int getWallpaperDesiredMinimumWidth() {
        return app.getWallpaperDesiredMinimumWidth();
    }

    @Override
    public void grantUriPermission(String toPackage, Uri uri, int modeFlags) {
        app.grantUriPermission(toPackage, uri, modeFlags);
    }

    @Override
    public boolean isDeviceProtectedStorage() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return app.isDeviceProtectedStorage();
        }
        return false;
    }

    @Override
    public boolean isRestricted() {
        return app.isRestricted();
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @Override
    public boolean isUiContext() {
        return app.isUiContext();
    }

    @RequiresApi(Build.VERSION_CODES.N)
    @Override
    public boolean moveDatabaseFrom(Context sourceContext, String name) {
        return app.moveDatabaseFrom(sourceContext, name);
    }

    @RequiresApi(Build.VERSION_CODES.N)
    @Override
    public boolean moveSharedPreferencesFrom(Context sourceContext, String name) {
        return app.moveSharedPreferencesFrom(sourceContext, name);
    }

    @Override
    public FileInputStream openFileInput(String name) throws FileNotFoundException {
        return app.openFileInput(name);
    }

    @Override
    public FileOutputStream openFileOutput(String name, int mode) throws FileNotFoundException {
        return app.openFileOutput(name, mode);
    }

    @Override
    public SQLiteDatabase openOrCreateDatabase(String name, int mode, SQLiteDatabase.CursorFactory factory) {
        return app.openOrCreateDatabase(name, mode, factory);
    }

    @Override
    public SQLiteDatabase openOrCreateDatabase(String name, int mode, SQLiteDatabase.CursorFactory factory, @Nullable DatabaseErrorHandler errorHandler) {
        return app.openOrCreateDatabase(name, mode, factory, errorHandler);
    }

    @Deprecated
    @Override
    public Drawable peekWallpaper() {
        return app.peekWallpaper();
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Override
    public void registerDeviceIdChangeListener(@NonNull Executor executor, @NonNull IntConsumer listener) {
        app.registerDeviceIdChangeListener(executor, listener);
    }

    @Override
    public Intent registerReceiver(@Nullable BroadcastReceiver receiver, IntentFilter filter) {
        return app.registerReceiver(receiver, filter);
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @Override
    public Intent registerReceiver(@Nullable BroadcastReceiver receiver, IntentFilter filter, int flags) {
        return app.registerReceiver(receiver, filter, flags);
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @Override
    public Intent registerReceiver(@Nullable BroadcastReceiver receiver, IntentFilter filter, @Nullable String broadcastPermission, @Nullable Handler scheduler, int flags) {
        return app.registerReceiver(receiver, filter, broadcastPermission, scheduler, flags);
    }

    @RequiresPermission(Manifest.permission.BROADCAST_STICKY)
    @Deprecated
    @Override
    public void removeStickyBroadcast(Intent intent) {
        app.removeStickyBroadcast(intent);
    }

    @RequiresPermission(allOf = {Manifest.permission.BROADCAST_STICKY, "android.permission.INTERACT_ACROSS_USERS"})
    @Deprecated
    @Override
    public void removeStickyBroadcastAsUser(Intent intent, UserHandle user) {
        app.removeStickyBroadcastAsUser(intent, user);
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @Override
    public void revokeSelfPermissionsOnKill(@NonNull Collection<String> permissions) {
        app.revokeSelfPermissionsOnKill(permissions);
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @Override
    public void revokeUriPermission(String targetPackage, Uri uri, int modeFlags) {
        app.revokeUriPermission(targetPackage, uri, modeFlags);
    }

    @Override
    public void revokeUriPermission(Uri uri, int modeFlags) {
        app.revokeUriPermission(uri, modeFlags);
    }

    @Override
    public void sendBroadcast(Intent intent) {
        app.sendBroadcast(intent);
    }

    @Override
    public void sendBroadcast(Intent intent, @Nullable String receiverPermission) {
        app.sendBroadcast(intent, receiverPermission);
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Override
    public void sendBroadcast(@NonNull Intent intent, @Nullable String receiverPermission, @Nullable Bundle options) {
        app.sendBroadcast(intent, receiverPermission, options);
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @Override
    public void sendOrderedBroadcast(@NonNull Intent intent, int initialCode, @Nullable String receiverPermission, @Nullable String receiverAppOp, @Nullable BroadcastReceiver resultReceiver, @Nullable Handler scheduler, @Nullable String initialData, @Nullable Bundle initialExtras, @Nullable Bundle options) {
        app.sendOrderedBroadcast(intent, initialCode, receiverPermission, receiverAppOp, resultReceiver, scheduler, initialData, initialExtras, options);
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Override
    public void sendOrderedBroadcast(@NonNull Intent intent, @Nullable String receiverPermission, @Nullable Bundle options) {
        app.sendOrderedBroadcast(intent, receiverPermission, options);
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Override
    public void sendOrderedBroadcast(@NonNull Intent intent, @Nullable String receiverPermission, @Nullable Bundle options, @Nullable BroadcastReceiver resultReceiver, @Nullable Handler scheduler, int initialCode, @Nullable String initialData, @Nullable Bundle initialExtras) {
        app.sendOrderedBroadcast(intent, receiverPermission, options, resultReceiver, scheduler, initialCode, initialData, initialExtras);
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @Override
    public void sendOrderedBroadcast(@NonNull Intent intent, @Nullable String receiverPermission, @Nullable String receiverAppOp, @Nullable BroadcastReceiver resultReceiver, @Nullable Handler scheduler, int initialCode, @Nullable String initialData, @Nullable Bundle initialExtras) {
        app.sendOrderedBroadcast(intent, receiverPermission, receiverAppOp, resultReceiver, scheduler, initialCode, initialData, initialExtras);
    }

    @RequiresPermission(Manifest.permission.BROADCAST_STICKY)
    @Deprecated
    @Override
    public void sendStickyBroadcast(Intent intent) {
        app.sendStickyBroadcast(intent);
    }

    @RequiresPermission(Manifest.permission.BROADCAST_STICKY)
    @Deprecated
    @Override
    public void sendStickyBroadcast(@NonNull Intent intent, @Nullable Bundle options) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            app.sendStickyBroadcast(intent, options);
        }
    }

    @RequiresPermission(allOf = {Manifest.permission.BROADCAST_STICKY, "android.permission.INTERACT_ACROSS_USERS"})
    @Deprecated
    @Override
    public void sendStickyBroadcastAsUser(Intent intent, UserHandle user) {
        app.sendStickyBroadcastAsUser(intent, user);
    }

    @RequiresPermission(Manifest.permission.BROADCAST_STICKY)
    @Deprecated
    @Override
    public void sendStickyOrderedBroadcast(Intent intent, @Nullable BroadcastReceiver resultReceiver, @Nullable Handler scheduler, int initialCode, @Nullable String initialData, @Nullable Bundle initialExtras) {
        app.sendStickyOrderedBroadcast(intent, resultReceiver, scheduler, initialCode, initialData, initialExtras);
    }

    @RequiresPermission(allOf = {Manifest.permission.BROADCAST_STICKY, "android.permission.INTERACT_ACROSS_USERS"})
    @Deprecated
    @Override
    public void sendStickyOrderedBroadcastAsUser(Intent intent, UserHandle user, @Nullable BroadcastReceiver resultReceiver, @Nullable Handler scheduler, int initialCode, @Nullable String initialData, @Nullable Bundle initialExtras) {
        app.sendStickyOrderedBroadcastAsUser(intent, user, resultReceiver, scheduler, initialCode, initialData, initialExtras);
    }

    @Override
    public void setTheme(int resid) {
        app.setTheme(resid);
    }

    @Deprecated
    @Override
    public void setWallpaper(Bitmap bitmap) throws IOException {
        app.setWallpaper(bitmap);
    }

    @Deprecated
    @Override
    public void setWallpaper(InputStream data) throws IOException {
        app.setWallpaper(data);
    }

    @Override
    public void startActivities(Intent[] intents) {
        app.startActivities(intents);
    }

    @Override
    public void startActivities(Intent[] intents, @Nullable Bundle options) {
        app.startActivities(intents, options);
    }

    @Override
    public void startActivity(Intent intent) {
        app.startActivity(intent);
    }

    @Override
    public void startActivity(Intent intent, @Nullable Bundle options) {
        app.startActivity(intent, options);
    }

    @Nullable
    @Override
    public ComponentName startForegroundService(Intent service) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return app.startForegroundService(service);
        }
        return null;
    }

    @Override
    public boolean startInstrumentation(ComponentName className, @Nullable String profileFile, @Nullable Bundle arguments) {
        return app.startInstrumentation(className, profileFile, arguments);
    }

    @Override
    public void startIntentSender(IntentSender intent, @Nullable Intent fillInIntent, int flagsMask, int flagsValues, int extraFlags) throws IntentSender.SendIntentException {
        app.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags);
    }

    @Override
    public void startIntentSender(IntentSender intent, @Nullable Intent fillInIntent, int flagsMask, int flagsValues, int extraFlags, @Nullable Bundle options) throws IntentSender.SendIntentException {
        app.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags, options);
    }

    @Nullable
    @Override
    public ComponentName startService(Intent service) {
        return app.startService(service);
    }

    @Override
    public boolean stopService(Intent name) {
        return app.stopService(name);
    }

    @Override
    public void unbindService(ServiceConnection conn) {
        app.unbindService(conn);
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Override
    public void unregisterDeviceIdChangeListener(@NonNull IntConsumer listener) {
        app.unregisterDeviceIdChangeListener(listener);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @Override
    public void updateServiceGroup(ServiceConnection conn, int group, int importance) {
        app.updateServiceGroup(conn, group, importance);
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Override
    public boolean bindIsolatedService(@NonNull Intent service, @NonNull BindServiceFlags flags, @NonNull String instanceName, @NonNull Executor executor, @NonNull ServiceConnection conn) {
        return app.bindIsolatedService(service, flags, instanceName, executor, conn);
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @Override
    public void revokeSelfPermissionOnKill(@NonNull String permName) {
        app.revokeSelfPermissionOnKill(permName);
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @Override
    public void sendBroadcastWithMultiplePermissions(@NonNull Intent intent, @NonNull String[] receiverPermissions) {
        app.sendBroadcastWithMultiplePermissions(intent, receiverPermissions);
    }
}
