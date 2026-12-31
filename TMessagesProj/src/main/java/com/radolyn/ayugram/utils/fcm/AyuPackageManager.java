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

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.IntentSender;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ArchivedPackageInfo;
import android.content.pm.ChangedPackages;
import android.content.pm.FeatureInfo;
import android.content.pm.InstallSourceInfo;
import android.content.pm.InstrumentationInfo;
import android.content.pm.ModuleInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.PermissionGroupInfo;
import android.content.pm.PermissionInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.content.pm.SharedLibraryInfo;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.content.pm.SigningInfoException;
import android.content.pm.VersionedPackage;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.UserHandle;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.security.cert.Certificate;
import java.security.cert.CertificateEncodingException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;

@Keep
public class AyuPackageManager extends PackageManager {

    private final PackageManager packageManager;
    private final Signature originalSignature;

    public AyuPackageManager(PackageManager packageManager, Context ctx) {
        this.packageManager = packageManager;

        Signature signature;
        try {
            signature = packageManager.getPackageInfo(ctx.getPackageName(), PackageManager.GET_SIGNATURES).signatures[0];
        } catch (Throwable e) {
            signature = null;
        }
        this.originalSignature = signature;
    }

    public Signature getOriginalSignature() {
        return originalSignature;
    }

    public PackageInfo getPackageInfo(@NonNull String packageName, int flags) throws PackageManager.NameNotFoundException {
        var info = packageManager.getPackageInfo(packageName, flags);
        if (info.packageName.startsWith("org.telegram.messenger")) {
            info.signatures = new Signature[]{new Signature("3082021730820180a0030201020204521f9d49300d06092a864886f70d0101050500305031193017060355040713105361696e742d50657465727362757267310b3009060355040a1302564b310b3009060355040b1302564b31193017060355040313104e696b6f6c6179204b75646173686f76301e170d3133303832393139313331335a170d3338303832333139313331335a305031193017060355040713105361696e742d50657465727362757267310b3009060355040a1302564b310b3009060355040b1302564b31193017060355040313104e696b6f6c6179204b75646173686f7630819f300d06092a864886f70d010101050003818d0030818902818100df5e993a0dec0ab5b557dfff77e0b2227186cbf13d1fd1ed8e9deb5650c5fd4467bb51bfa585228d084bd27045f7415b7c4e38f08be362639a2eeb9b0c749da460f2705f6a7e14aca76abe3360af00b719cc5f3ff4d4da05958327e948b3679e6417ad7baa8779b9d689799ba345839a049fd44362499054a0803a0178c773790203010001300d06092a864886f70d010105050003818100dda58cdd90159c431ecc4a15902eafb07a50e01ba9d4f8e655ec14b06bd8e8771239710a28991039e02e352762eb524af07602bbdfb479d3718658a534d411dfab30122c8d0a5efd165a620669d80a221a04ac7d68b3811150c769cf97d3274be9b9f27c4c5877eabbcf8990409e5943df8deb509fa83d68eabc74f7c5976743")};
        }

        return info;
    }


    public PackageInfo getPackageInfo(@NonNull String packageName, @NonNull PackageManager.PackageInfoFlags flags) throws PackageManager.NameNotFoundException {
        return packageManager.getPackageInfo(packageName, flags);
    }

    public PackageInfo getPackageInfo(@NonNull VersionedPackage versionedPackage, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getPackageInfo(versionedPackage, flags);
    }


    public PackageInfo getPackageInfo(@NonNull VersionedPackage versionedPackage, @NonNull PackageManager.PackageInfoFlags flags) throws PackageManager.NameNotFoundException {
        return packageManager.getPackageInfo(versionedPackage, flags);
    }

    public String[] currentToCanonicalPackageNames(@NonNull String[] packageNames) {
        return packageManager.currentToCanonicalPackageNames(packageNames);
    }

    public String[] canonicalToCurrentPackageNames(@NonNull String[] packageNames) {
        return packageManager.canonicalToCurrentPackageNames(packageNames);
    }


    public Intent getLaunchIntentForPackage(@NonNull String packageName) {
        return packageManager.getLaunchIntentForPackage(packageName);
    }


    public Intent getLeanbackLaunchIntentForPackage(@NonNull String packageName) {
        return packageManager.getLeanbackLaunchIntentForPackage(packageName);
    }


    public IntentSender getLaunchIntentSenderForPackage(@NonNull String packageName) {
        return packageManager.getLaunchIntentSenderForPackage(packageName);
    }

    public int[] getPackageGids(@NonNull String packageName) throws PackageManager.NameNotFoundException {
        return packageManager.getPackageGids(packageName);
    }

    public int[] getPackageGids(@NonNull String packageName, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getPackageGids(packageName, flags);
    }


    public int[] getPackageGids(@NonNull String packageName, @NonNull PackageManager.PackageInfoFlags flags) throws PackageManager.NameNotFoundException {
        return packageManager.getPackageGids(packageName, flags);
    }

    public int getPackageUid(@NonNull String packageName, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getPackageUid(packageName, flags);
    }

    public int getPackageUid(@NonNull String packageName, @NonNull PackageManager.PackageInfoFlags flags) throws PackageManager.NameNotFoundException {
        return packageManager.getPackageUid(packageName, flags);
    }

    public int getPackageUidAsUser(String packageName, int userId) throws NameNotFoundException {
        return getPackageUidAsUser(packageName, 0, userId);
    }

    public int getPackageUidAsUser(String packageName, int flags, int userId)
            throws NameNotFoundException {
        return getPackageUidAsUser(packageName, PackageInfoFlags.of(flags), userId);
    }

    public int getPackageUidAsUser(String packageName, PackageInfoFlags flags, int userId)
            throws NameNotFoundException {
        try {
            var clazz = PackageManager.class;
            return (int) clazz.getMethod("getPackageUidAsUser", String.class, PackageInfoFlags.class, int.class).invoke(packageManager, packageName, flags, userId);
        } catch (Exception ex) {
        }

        try {
            int uid = packageManager.getPackageUid(packageName, flags);
            if (uid >= 0) {
                return uid;
            }
        } catch (Throwable e) {
            throw new Error("Your ROM is not supported. Please report crash log to devs.", e);
        }
        throw new NameNotFoundException(packageName);
    }

    @Keep
    public ApplicationInfo getApplicationInfoAsUser(String packageName, int flags, int userId)
            throws NameNotFoundException {
        return getApplicationInfoAsUser(packageName, ApplicationInfoFlags.of(flags), userId);
    }

    public ApplicationInfo getApplicationInfoAsUser(String packageName, ApplicationInfoFlags flags,
                                                    int userId) throws NameNotFoundException {
        try {
            var clazz = PackageManager.class;
            return (ApplicationInfo) clazz.getMethod("getApplicationInfoAsUser", String.class, ApplicationInfoFlags.class, int.class).invoke(packageManager, packageName, flags, userId);
        } catch (Exception ex) {
        }

        return null;
    }

    public PermissionInfo getPermissionInfo(@NonNull String permName, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getPermissionInfo(permName, flags);
    }


    public List<PermissionInfo> queryPermissionsByGroup(@androidx.annotation.Nullable String permissionGroup, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.queryPermissionsByGroup(permissionGroup, flags);
    }


    public PermissionGroupInfo getPermissionGroupInfo(@NonNull String groupName, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getPermissionGroupInfo(groupName, flags);
    }


    public List<PermissionGroupInfo> getAllPermissionGroups(int flags) {
        return packageManager.getAllPermissionGroups(flags);
    }

    public void getPlatformPermissionsForGroup(@NonNull String permissionGroupName, @NonNull Executor executor, @NonNull Consumer<List<String>> callback) {
        packageManager.getPlatformPermissionsForGroup(permissionGroupName, executor, callback);
    }

    public void getGroupOfPlatformPermission(@NonNull String permissionName, @NonNull Executor executor, @NonNull Consumer<String> callback) {
        packageManager.getGroupOfPlatformPermission(permissionName, executor, callback);
    }


    public ApplicationInfo getApplicationInfo(@NonNull String packageName, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getApplicationInfo(packageName, flags);
    }


    public ApplicationInfo getApplicationInfo(@NonNull String packageName, @NonNull PackageManager.ApplicationInfoFlags flags) throws PackageManager.NameNotFoundException {
        return packageManager.getApplicationInfo(packageName, flags);
    }

    public int getTargetSdkVersion(@NonNull String packageName) throws PackageManager.NameNotFoundException {
        return packageManager.getTargetSdkVersion(packageName);
    }


    public ActivityInfo getActivityInfo(@NonNull ComponentName component, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getActivityInfo(component, flags);
    }


    public ActivityInfo getActivityInfo(@NonNull ComponentName component, @NonNull PackageManager.ComponentInfoFlags flags) throws PackageManager.NameNotFoundException {
        return packageManager.getActivityInfo(component, flags);
    }


    public ActivityInfo getReceiverInfo(@NonNull ComponentName component, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getReceiverInfo(component, flags);
    }


    public ActivityInfo getReceiverInfo(@NonNull ComponentName component, @NonNull PackageManager.ComponentInfoFlags flags) throws PackageManager.NameNotFoundException {
        return packageManager.getReceiverInfo(component, flags);
    }


    public ServiceInfo getServiceInfo(@NonNull ComponentName component, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getServiceInfo(component, flags);
    }


    public ServiceInfo getServiceInfo(@NonNull ComponentName component, @NonNull PackageManager.ComponentInfoFlags flags) throws PackageManager.NameNotFoundException {
        return packageManager.getServiceInfo(component, flags);
    }


    public ProviderInfo getProviderInfo(@NonNull ComponentName component, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getProviderInfo(component, flags);
    }


    public ProviderInfo getProviderInfo(@NonNull ComponentName component, @NonNull PackageManager.ComponentInfoFlags flags) throws PackageManager.NameNotFoundException {
        return packageManager.getProviderInfo(component, flags);
    }


    public ModuleInfo getModuleInfo(@NonNull String packageName, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getModuleInfo(packageName, flags);
    }


    public List<ModuleInfo> getInstalledModules(int flags) {
        return packageManager.getInstalledModules(flags);
    }


    public List<PackageInfo> getInstalledPackages(int flags) {
        return packageManager.getInstalledPackages(flags);
    }


    public List<PackageInfo> getInstalledPackages(@NonNull PackageManager.PackageInfoFlags flags) {
        return packageManager.getInstalledPackages(flags);
    }


    public List<PackageInfo> getPackagesHoldingPermissions(@NonNull String[] permissions, int flags) {
        return packageManager.getPackagesHoldingPermissions(permissions, flags);
    }


    public List<PackageInfo> getPackagesHoldingPermissions(@NonNull String[] permissions, @NonNull PackageManager.PackageInfoFlags flags) {
        return packageManager.getPackagesHoldingPermissions(permissions, flags);
    }

    public int checkPermission(@NonNull String permName, @NonNull String packageName) {
        return packageManager.checkPermission(permName, packageName);
    }

    public boolean isPermissionRevokedByPolicy(@NonNull String permName, @NonNull String packageName) {
        return packageManager.isPermissionRevokedByPolicy(permName, packageName);
    }

    public boolean addPermission(@NonNull PermissionInfo info) {
        return packageManager.addPermission(info);
    }

    public boolean addPermissionAsync(@NonNull PermissionInfo info) {
        return packageManager.addPermissionAsync(info);
    }

    public void removePermission(@NonNull String permName) {
        packageManager.removePermission(permName);
    }


    public Set<String> getWhitelistedRestrictedPermissions(@NonNull String packageName, int whitelistFlag) {
        return packageManager.getWhitelistedRestrictedPermissions(packageName, whitelistFlag);
    }

    public boolean addWhitelistedRestrictedPermission(@NonNull String packageName, @NonNull String permName, int whitelistFlags) {
        return packageManager.addWhitelistedRestrictedPermission(packageName, permName, whitelistFlags);
    }

    public boolean removeWhitelistedRestrictedPermission(@NonNull String packageName, @NonNull String permName, int whitelistFlags) {
        return packageManager.removeWhitelistedRestrictedPermission(packageName, permName, whitelistFlags);
    }

    public boolean setAutoRevokeWhitelisted(@NonNull String packageName, boolean whitelisted) {
        return packageManager.setAutoRevokeWhitelisted(packageName, whitelisted);
    }

    public boolean isAutoRevokeWhitelisted(@NonNull String packageName) {
        return packageManager.isAutoRevokeWhitelisted(packageName);
    }


    public CharSequence getBackgroundPermissionOptionLabel() {
        return packageManager.getBackgroundPermissionOptionLabel();
    }

    public int checkSignatures(@NonNull String packageName1, @NonNull String packageName2) {
        return packageManager.checkSignatures(packageName1, packageName2);
    }

    public int checkSignatures(int uid1, int uid2) {
        return packageManager.checkSignatures(uid1, uid2);
    }


    public String[] getPackagesForUid(int uid) {
        return packageManager.getPackagesForUid(uid);
    }


    public String getNameForUid(int uid) {
        return packageManager.getNameForUid(uid);
    }


    public List<ApplicationInfo> getInstalledApplications(int flags) {
        return packageManager.getInstalledApplications(flags);
    }


    public List<ApplicationInfo> getInstalledApplications(@NonNull PackageManager.ApplicationInfoFlags flags) {
        return packageManager.getInstalledApplications(flags);
    }

    public boolean isInstantApp() {
        return packageManager.isInstantApp();
    }

    public boolean isInstantApp(@NonNull String packageName) {
        return packageManager.isInstantApp(packageName);
    }

    public int getInstantAppCookieMaxBytes() {
        return packageManager.getInstantAppCookieMaxBytes();
    }


    public byte[] getInstantAppCookie() {
        return packageManager.getInstantAppCookie();
    }

    public void clearInstantAppCookie() {
        packageManager.clearInstantAppCookie();
    }

    public void updateInstantAppCookie(@androidx.annotation.Nullable byte[] cookie) {
        packageManager.updateInstantAppCookie(cookie);
    }


    public String[] getSystemSharedLibraryNames() {
        return packageManager.getSystemSharedLibraryNames();
    }


    public List<SharedLibraryInfo> getSharedLibraries(int flags) {
        return packageManager.getSharedLibraries(flags);
    }


    public List<SharedLibraryInfo> getSharedLibraries(@NonNull PackageManager.PackageInfoFlags flags) {
        return packageManager.getSharedLibraries(flags);
    }


    public ChangedPackages getChangedPackages(int sequenceNumber) {
        return packageManager.getChangedPackages(sequenceNumber);
    }


    public FeatureInfo[] getSystemAvailableFeatures() {
        return packageManager.getSystemAvailableFeatures();
    }

    public boolean hasSystemFeature(@NonNull String featureName) {
        return packageManager.hasSystemFeature(featureName);
    }

    public boolean hasSystemFeature(@NonNull String featureName, int version) {
        return packageManager.hasSystemFeature(featureName, version);
    }


    public ResolveInfo resolveActivity(@NonNull Intent intent, int flags) {
        return packageManager.resolveActivity(intent, flags);
    }


    public ResolveInfo resolveActivity(@NonNull Intent intent, @NonNull PackageManager.ResolveInfoFlags flags) {
        return packageManager.resolveActivity(intent, flags);
    }


    public List<ResolveInfo> queryIntentActivities(@NonNull Intent intent, int flags) {
        return packageManager.queryIntentActivities(intent, flags);
    }


    public List<ResolveInfo> queryIntentActivities(@NonNull Intent intent, @NonNull PackageManager.ResolveInfoFlags flags) {
        return packageManager.queryIntentActivities(intent, flags);
    }


    public List<ResolveInfo> queryIntentActivityOptions(@androidx.annotation.Nullable ComponentName caller, @androidx.annotation.Nullable Intent[] specifics, @NonNull Intent intent, int flags) {
        return packageManager.queryIntentActivityOptions(caller, specifics, intent, flags);
    }


    public List<ResolveInfo> queryIntentActivityOptions(@androidx.annotation.Nullable ComponentName caller, @androidx.annotation.Nullable List<Intent> specifics, @NonNull Intent intent, @NonNull PackageManager.ResolveInfoFlags flags) {
        return packageManager.queryIntentActivityOptions(caller, specifics, intent, flags);
    }


    public List<ResolveInfo> queryBroadcastReceivers(@NonNull Intent intent, int flags) {
        return packageManager.queryBroadcastReceivers(intent, flags);
    }


    public List<ResolveInfo> queryBroadcastReceivers(@NonNull Intent intent, @NonNull PackageManager.ResolveInfoFlags flags) {
        return packageManager.queryBroadcastReceivers(intent, flags);
    }


    public ResolveInfo resolveService(@NonNull Intent intent, int flags) {
        return packageManager.resolveService(intent, flags);
    }


    public ResolveInfo resolveService(@NonNull Intent intent, @NonNull PackageManager.ResolveInfoFlags flags) {
        return packageManager.resolveService(intent, flags);
    }


    public List<ResolveInfo> queryIntentServices(@NonNull Intent intent, int flags) {
        return packageManager.queryIntentServices(intent, flags);
    }


    public List<ResolveInfo> queryIntentServices(@NonNull Intent intent, @NonNull PackageManager.ResolveInfoFlags flags) {
        return packageManager.queryIntentServices(intent, flags);
    }


    public List<ResolveInfo> queryIntentContentProviders(@NonNull Intent intent, int flags) {
        return packageManager.queryIntentContentProviders(intent, flags);
    }


    public List<ResolveInfo> queryIntentContentProviders(@NonNull Intent intent, @NonNull PackageManager.ResolveInfoFlags flags) {
        return packageManager.queryIntentContentProviders(intent, flags);
    }


    public ProviderInfo resolveContentProvider(@NonNull String authority, int flags) {
        return packageManager.resolveContentProvider(authority, flags);
    }


    public ProviderInfo resolveContentProvider(@NonNull String authority, @NonNull PackageManager.ComponentInfoFlags flags) {
        return packageManager.resolveContentProvider(authority, flags);
    }


    public List<ProviderInfo> queryContentProviders(@androidx.annotation.Nullable String processName, int uid, int flags) {
        return packageManager.queryContentProviders(processName, uid, flags);
    }


    public List<ProviderInfo> queryContentProviders(@androidx.annotation.Nullable String processName, int uid, @NonNull PackageManager.ComponentInfoFlags flags) {
        return packageManager.queryContentProviders(processName, uid, flags);
    }


    public InstrumentationInfo getInstrumentationInfo(@NonNull ComponentName className, int flags) throws PackageManager.NameNotFoundException {
        return packageManager.getInstrumentationInfo(className, flags);
    }


    public List<InstrumentationInfo> queryInstrumentation(@NonNull String targetPackage, int flags) {
        return packageManager.queryInstrumentation(targetPackage, flags);
    }


    public Drawable getDrawable(@NonNull String packageName, int resid, @androidx.annotation.Nullable ApplicationInfo appInfo) {
        return packageManager.getDrawable(packageName, resid, appInfo);
    }


    public Drawable getActivityIcon(@NonNull ComponentName activityName) throws PackageManager.NameNotFoundException {
        return packageManager.getActivityIcon(activityName);
    }


    public Drawable getActivityIcon(@NonNull Intent intent) throws PackageManager.NameNotFoundException {
        return packageManager.getActivityIcon(intent);
    }


    public Drawable getActivityBanner(@NonNull ComponentName activityName) throws PackageManager.NameNotFoundException {
        return packageManager.getActivityBanner(activityName);
    }


    public Drawable getActivityBanner(@NonNull Intent intent) throws PackageManager.NameNotFoundException {
        return packageManager.getActivityBanner(intent);
    }


    public Drawable getDefaultActivityIcon() {
        return packageManager.getDefaultActivityIcon();
    }


    public Drawable getApplicationIcon(@NonNull ApplicationInfo info) {
        return packageManager.getApplicationIcon(info);
    }


    public Drawable getApplicationIcon(@NonNull String packageName) throws PackageManager.NameNotFoundException {
        return packageManager.getApplicationIcon(packageName);
    }


    public Drawable getApplicationBanner(@NonNull ApplicationInfo info) {
        return packageManager.getApplicationBanner(info);
    }


    public Drawable getApplicationBanner(@NonNull String packageName) throws PackageManager.NameNotFoundException {
        return packageManager.getApplicationBanner(packageName);
    }


    public Drawable getActivityLogo(@NonNull ComponentName activityName) throws PackageManager.NameNotFoundException {
        return packageManager.getActivityLogo(activityName);
    }


    public Drawable getActivityLogo(@NonNull Intent intent) throws PackageManager.NameNotFoundException {
        return packageManager.getActivityLogo(intent);
    }


    public Drawable getApplicationLogo(@NonNull ApplicationInfo info) {
        return packageManager.getApplicationLogo(info);
    }


    public Drawable getApplicationLogo(@NonNull String packageName) throws PackageManager.NameNotFoundException {
        return packageManager.getApplicationLogo(packageName);
    }


    public Drawable getUserBadgedIcon(@NonNull Drawable drawable, @NonNull UserHandle user) {
        return packageManager.getUserBadgedIcon(drawable, user);
    }


    public Drawable getUserBadgedDrawableForDensity(@NonNull Drawable drawable, @NonNull UserHandle user, @androidx.annotation.Nullable Rect badgeLocation, int badgeDensity) {
        return packageManager.getUserBadgedDrawableForDensity(drawable, user, badgeLocation, badgeDensity);
    }


    public CharSequence getUserBadgedLabel(@NonNull CharSequence label, @NonNull UserHandle user) {
        return packageManager.getUserBadgedLabel(label, user);
    }


    public CharSequence getText(@NonNull String packageName, int resid, @androidx.annotation.Nullable ApplicationInfo appInfo) {
        return packageManager.getText(packageName, resid, appInfo);
    }


    public XmlResourceParser getXml(@NonNull String packageName, int resid, @androidx.annotation.Nullable ApplicationInfo appInfo) {
        return packageManager.getXml(packageName, resid, appInfo);
    }


    public CharSequence getApplicationLabel(@NonNull ApplicationInfo info) {
        return packageManager.getApplicationLabel(info);
    }


    public Resources getResourcesForActivity(@NonNull ComponentName activityName) throws PackageManager.NameNotFoundException {
        return packageManager.getResourcesForActivity(activityName);
    }


    public Resources getResourcesForApplication(@NonNull ApplicationInfo app) throws PackageManager.NameNotFoundException {
        return packageManager.getResourcesForApplication(app);
    }


    public Resources getResourcesForApplication(@NonNull ApplicationInfo app, @androidx.annotation.Nullable Configuration configuration) throws PackageManager.NameNotFoundException {
        return packageManager.getResourcesForApplication(app, configuration);
    }


    public Resources getResourcesForApplication(@NonNull String packageName) throws PackageManager.NameNotFoundException {
        return packageManager.getResourcesForApplication(packageName);
    }


    public PackageInfo getPackageArchiveInfo(@NonNull String archiveFilePath, int flags) {
        return packageManager.getPackageArchiveInfo(archiveFilePath, flags);
    }


    public PackageInfo getPackageArchiveInfo(@NonNull String archiveFilePath, @NonNull PackageManager.PackageInfoFlags flags) {
        return packageManager.getPackageArchiveInfo(archiveFilePath, flags);
    }

    public void verifyPendingInstall(int id, int verificationCode) {
        packageManager.verifyPendingInstall(id, verificationCode);
    }

    public void extendVerificationTimeout(int id, int verificationCodeAtTimeout, long millisecondsToDelay) {
        packageManager.extendVerificationTimeout(id, verificationCodeAtTimeout, millisecondsToDelay);
    }

    public void setInstallerPackageName(@NonNull String targetPackage, @androidx.annotation.Nullable String installerPackageName) {
        packageManager.setInstallerPackageName(targetPackage, installerPackageName);
    }


    @Deprecated
    public String getInstallerPackageName(@NonNull String packageName) {
        return packageManager.getInstallerPackageName(packageName);
    }


    public InstallSourceInfo getInstallSourceInfo(@NonNull String packageName) throws PackageManager.NameNotFoundException {
        return packageManager.getInstallSourceInfo(packageName);
    }

    @Deprecated
    public void addPackageToPreferred(@NonNull String packageName) {
        packageManager.addPackageToPreferred(packageName);
    }

    @Deprecated
    public void removePackageFromPreferred(@NonNull String packageName) {
        packageManager.removePackageFromPreferred(packageName);
    }


    @Deprecated
    public List<PackageInfo> getPreferredPackages(int flags) {
        return packageManager.getPreferredPackages(flags);
    }

    @Deprecated
    public void addPreferredActivity(@NonNull IntentFilter filter, int match, @androidx.annotation.Nullable ComponentName[] set, @NonNull ComponentName activity) {
        packageManager.addPreferredActivity(filter, match, set, activity);
    }

    @Deprecated
    public void clearPackagePreferredActivities(@NonNull String packageName) {
        packageManager.clearPackagePreferredActivities(packageName);
    }

    @Deprecated
    public int getPreferredActivities(@NonNull List<IntentFilter> outFilters, @NonNull List<ComponentName> outActivities, @androidx.annotation.Nullable String packageName) {
        return packageManager.getPreferredActivities(outFilters, outActivities, packageName);
    }

    public void setComponentEnabledSetting(@NonNull ComponentName componentName, int newState, int flags) {
        packageManager.setComponentEnabledSetting(componentName, newState, flags);
    }

    public void setComponentEnabledSettings(@NonNull List<PackageManager.ComponentEnabledSetting> settings) {
        packageManager.setComponentEnabledSettings(settings);
    }

    public int getComponentEnabledSetting(@NonNull ComponentName componentName) {
        return packageManager.getComponentEnabledSetting(componentName);
    }

    public boolean getSyntheticAppDetailsActivityEnabled(@NonNull String packageName) {
        return packageManager.getSyntheticAppDetailsActivityEnabled(packageName);
    }

    public void setApplicationEnabledSetting(@NonNull String packageName, int newState, int flags) {
        packageManager.setApplicationEnabledSetting(packageName, newState, flags);
    }

    public int getApplicationEnabledSetting(@NonNull String packageName) {
        return packageManager.getApplicationEnabledSetting(packageName);
    }

    public boolean isSafeMode() {
        return packageManager.isSafeMode();
    }

    public boolean isPackageSuspended(@NonNull String packageName) throws PackageManager.NameNotFoundException {
        return packageManager.isPackageSuspended(packageName);
    }

    public boolean isPackageSuspended() {
        return packageManager.isPackageSuspended();
    }


    public Bundle getSuspendedPackageAppExtras() {
        return packageManager.getSuspendedPackageAppExtras();
    }

    public void setApplicationCategoryHint(@NonNull String packageName, int categoryHint) {
        packageManager.setApplicationCategoryHint(packageName, categoryHint);
    }

    public boolean isDeviceUpgrading() {
        return packageManager.isDeviceUpgrading();
    }


    public PackageInstaller getPackageInstaller() {
        return packageManager.getPackageInstaller();
    }

    public boolean canRequestPackageInstalls() {
        return packageManager.canRequestPackageInstalls();
    }

    public boolean hasSigningCertificate(@NonNull String packageName, @NonNull byte[] certificate, int type) {
        return packageManager.hasSigningCertificate(packageName, certificate, type);
    }

    public boolean hasSigningCertificate(int uid, @NonNull byte[] certificate, int type) {
        return packageManager.hasSigningCertificate(uid, certificate, type);
    }

    public void requestChecksums(@NonNull String packageName, boolean includeSplits, int required, @NonNull List<Certificate> trustedInstallers, @NonNull PackageManager.OnChecksumsReadyListener onChecksumsReadyListener) throws CertificateEncodingException, PackageManager.NameNotFoundException {
        packageManager.requestChecksums(packageName, includeSplits, required, trustedInstallers, onChecksumsReadyListener);
    }

    public boolean isAutoRevokeWhitelisted() {
        return packageManager.isAutoRevokeWhitelisted();
    }

    public boolean isDefaultApplicationIcon(@NonNull Drawable drawable) {
        return packageManager.isDefaultApplicationIcon(drawable);
    }

    public void setMimeGroup(@NonNull String mimeGroup, @NonNull Set<String> mimeTypes) {
        packageManager.setMimeGroup(mimeGroup, mimeTypes);
    }


    public Set<String> getMimeGroup(@NonNull String mimeGroup) {
        return packageManager.getMimeGroup(mimeGroup);
    }


    public PackageManager.Property getProperty(@NonNull String propertyName, @NonNull String packageName) throws PackageManager.NameNotFoundException {
        return packageManager.getProperty(propertyName, packageName);
    }


    public PackageManager.Property getProperty(@NonNull String propertyName, @NonNull ComponentName component) throws PackageManager.NameNotFoundException {
        return packageManager.getProperty(propertyName, component);
    }


    public List<PackageManager.Property> queryApplicationProperty(@NonNull String propertyName) {
        return packageManager.queryApplicationProperty(propertyName);
    }


    public List<PackageManager.Property> queryActivityProperty(@NonNull String propertyName) {
        return packageManager.queryActivityProperty(propertyName);
    }


    public List<PackageManager.Property> queryProviderProperty(@NonNull String propertyName) {
        return packageManager.queryProviderProperty(propertyName);
    }


    public List<PackageManager.Property> queryReceiverProperty(@NonNull String propertyName) {
        return packageManager.queryReceiverProperty(propertyName);
    }


    public List<PackageManager.Property> queryServiceProperty(@NonNull String propertyName) {
        return packageManager.queryServiceProperty(propertyName);
    }

    public boolean canPackageQuery(@NonNull String sourcePackageName, @NonNull String targetPackageName) throws PackageManager.NameNotFoundException {
        return packageManager.canPackageQuery(sourcePackageName, targetPackageName);
    }


    public boolean[] canPackageQuery(@NonNull String sourcePackageName, @NonNull String[] targetPackageNames) throws PackageManager.NameNotFoundException {
        return packageManager.canPackageQuery(sourcePackageName, targetPackageNames);
    }

    public void relinquishUpdateOwnership(@NonNull String targetPackage) {
        packageManager.relinquishUpdateOwnership(targetPackage);
    }

    public String getPermissionControllerPackageName() {
        try {
            var clazz = PackageManager.class;
            return (String) clazz.getMethod("getPermissionControllerPackageName").invoke(packageManager);
        } catch (Exception ex) {
        }
        return null;
    }

    @Override
    public <T> T parseAndroidManifest(@NonNull File apkFile, @NonNull Function<XmlResourceParser, T> parserFunction) throws IOException {
        return packageManager.parseAndroidManifest(apkFile, parserFunction);
    }

    @Override
    public <T> T parseAndroidManifest(@NonNull ParcelFileDescriptor apkFileDescriptor, @NonNull Function<XmlResourceParser, T> parserFunction) throws IOException {
        return packageManager.parseAndroidManifest(apkFileDescriptor, parserFunction);
    }

    @Override
    public boolean isPackageStopped(@NonNull String packageName) throws NameNotFoundException {
        return packageManager.isPackageStopped(packageName);
    }

    @Override
    public boolean isAppArchivable(@NonNull String packageName) throws NameNotFoundException {
        return packageManager.isAppArchivable(packageName);
    }

    @NonNull
    public static SigningInfo getVerifiedSigningInfo(@NonNull String path, int minAppSigningSchemeVersion) throws SigningInfoException {
        return PackageManager.getVerifiedSigningInfo(path, minAppSigningSchemeVersion);
    }

    @Nullable
    @Override
    public ArchivedPackageInfo getArchivedPackage(@NonNull String packageName) {
        return packageManager.getArchivedPackage(packageName);
    }
}
