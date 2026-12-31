/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.SystemFonts;
import android.os.Build;
import android.support.annotation.RequiresApi;
import android.text.TextUtils;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.FontMode;
import com.exteragram.messenger.fonts.CustomFonts;

import org.lsposed.hiddenapibypass.HiddenApiBypass;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

public class FontUtils {

    private static final int CANVAS_SIZE = AndroidUtilities.dp(20);
    private static final Paint PAINT;
    private static final int WEIGHT_NORMAL = 400;
    private static final int WEIGHT_MEDIUM = 500;
    private static final int WEIGHT_BOLD = 700;
    private static final int WEIGHT_EXTRA_BOLD = 800;
    public static final String SANS_SERIF = "sans-serif";
    private static final String SANS_SERIF_MEDIUM = "sans-serif-medium";
    private static final Field PENDING_TYPEFACE = findInstanceField(Typeface.class, "mPendingTypeface", Build.VERSION_CODES.BAKLAVA);
    private static final Field TYPEFACE_EXT = findInstanceField(Typeface.class, "mTypefaceExt", Build.VERSION_CODES.Q);
    private static final Method TYPEFACE_EXT_IS_SYSTEM = findTypefaceExtMethod("isSystemTypeface");
    private static final Method TYPEFACE_EXT_SET_SYSTEM = findTypefaceExtMethod("setSystemTypeface", boolean.class);
    private static final Class<?> OPLUS_FONT_UTILS = findOplusFontClass();
    private static final Field OPLUS_REPLACE_FONT = findOplusFontField("sReplaceFont");
    private static final Field OPLUS_CHECK_CTS = findOplusFontField("sIsCheckCTS");
    private static final Field OPLUS_FLIP_FONT_USED = findOplusFontField("isFlipFontUsed");
    private static final Typeface SYSTEM_SANS = resolveSystemFamily(SANS_SERIF);
    private static final Typeface SYSTEM_SANS_MEDIUM = resolveSystemFamily(SANS_SERIF_MEDIUM);
    private static final Typeface SYSTEM_SANS_BLACK = resolveSystemFamily("sans-serif-black");
    private static final Typeface SYSTEM_SANS_CONDENSED = resolveSystemFamily("sans-serif-condensed");
    private static final String SYSTEM_FALLBACK_FAMILY = "extera-system-sans";
    private static final String VENDOR_TEST_TEXT = "Rag";
    private static final String CONFIG_BODY_FONT = "config_bodyFontFamily";
    private static final String CONFIG_BODY_FONT_MEDIUM = "config_bodyFontFamilyMedium";
    private static final String ROBOTO_METRICS_TEST_TEXT = "Hamburgefontsiv0123456789";
    private static final float ROBOTO_METRICS_MAX_DIFFERENCE = 0.01f;
    public static boolean loadSystemEmojiFailed = false;
    private static volatile Boolean mediumWeightSupported = null;
    private static volatile Boolean italicSupported = null;
    private static final VendorSans[] VENDOR_SANS = {
            new VendorSans("google", "pixel",
                    new String[]{"google-sans-text", "google-sans"},
                    new String[]{"variable-title-medium-emphasized", "variable-title-medium"},
                    new String[]{"googlesanstext", "google-sans-text", "googlesans", "google-sans"}),
            new VendorSans("samsung", null, new String[]{"sec"}, null, null),
    };
    private static volatile boolean vendorSansResolved;
    private static Typeface vendorSans;
    private static Typeface vendorSansMedium;
    private static SystemTypefaces systemTypefaces;
    private static boolean systemFallbackChecked;
    private static boolean systemFallbackRegistered;
    private static volatile Typeface systemPreviewRegular;
    private static volatile Typeface systemPreviewMedium;
    private static Typeface systemEmojiTypeface;

    static {
        PAINT = new Paint();
        PAINT.setTextSize(CANVAS_SIZE);
        PAINT.setAntiAlias(true);
        PAINT.setSubpixelText(false);
        PAINT.setFakeBoldText(false);
    }

    private static String getTestText() {
        String lang = null;
        try {
            Locale locale = LocaleController.hasInstance()
                    ? LocaleController.getInstance().getCurrentLocale()
                    : Locale.getDefault();
            if (locale != null) {
                lang = locale.getLanguage();
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        if (lang == null) {
            lang = "en";
        }
        if (List.of("zh", "ja", "ko").contains(lang)) {
            return "你好";
        } else if (List.of("ar", "fa").contains(lang)) {
            return "مرحبا";
        } else if ("iw".equals(lang)) {
            return "שלום";
        } else if ("th".equals(lang)) {
            return "สวัสดี";
        } else if ("hi".equals(lang)) {
            return "नमस्ते";
        } else if (List.of("ru", "uk", "ky", "be", "sr").contains(lang)) {
            return "Привет";
        }
        return "R";
    }

    public static boolean isMediumWeightSupported() {
        if (ExteraConfig.getFontMode() != FontMode.SYSTEM) {
            return true;
        }
        if (mediumWeightSupported == null) {
            synchronized (FontUtils.class) {
                if (mediumWeightSupported == null) {
                    mediumWeightSupported = supportsMediumWeight();
                    FileLog.d("mediumWeightSupported = " + mediumWeightSupported);
                }
            }
        }
        return mediumWeightSupported;
    }

    public static boolean isItalicSupported() {
        if (ExteraConfig.getFontMode() != FontMode.SYSTEM) {
            return true;
        }
        if (italicSupported == null) {
            synchronized (FontUtils.class) {
                if (italicSupported == null) {
                    italicSupported = rendersDifferently(createWeightedSansTypeface(WEIGHT_NORMAL, false), createWeightedSansTypeface(WEIGHT_NORMAL, true));
                    FileLog.d("italicSupported = " + italicSupported);
                }
            }
        }
        return italicSupported;
    }

    private static boolean rendersDifferently(Typeface typeface1, Typeface typeface2) {
        return rendersDifferently(typeface1, typeface2, getTestText());
    }

    private static boolean rendersDifferently(Typeface typeface1, Typeface typeface2, String text) {
        Canvas canvas = new Canvas();

        Bitmap bitmap1 = Bitmap.createBitmap(CANVAS_SIZE * 2, CANVAS_SIZE, Bitmap.Config.ARGB_8888);
        Bitmap bitmap2 = Bitmap.createBitmap(CANVAS_SIZE * 2, CANVAS_SIZE, Bitmap.Config.ARGB_8888);
        synchronized (PAINT) {
            canvas.setBitmap(bitmap1);
            PAINT.setTypeface(typeface1);
            canvas.drawText(text, 0, CANVAS_SIZE, PAINT);

            canvas.setBitmap(bitmap2);
            PAINT.setTypeface(typeface2);
            canvas.drawText(text, 0, CANVAS_SIZE, PAINT);
            PAINT.setTypeface(null);
        }

        boolean different = !bitmap1.sameAs(bitmap2);
        AndroidUtilities.recycleBitmaps(List.of(bitmap1, bitmap2));
        return different;
    }

    private static boolean differsFromRegular(Typeface typeface, boolean italic) {
        return rendersDifferently(createWeightedSansTypeface(WEIGHT_NORMAL, italic), typeface);
    }

    private static boolean supportsMediumWeight() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                differsFromRegular(createWeightedSansTypeface(WEIGHT_MEDIUM, false), false)) {
            return true;
        }
        return differsFromRegular(SYSTEM_SANS_MEDIUM, false);
    }

    private static final class VendorSans {
        final String manufacturer;
        final String modelPrefix;
        final String[] families;
        final String[] mediumFamilies;
        final String[] fileNames;

        VendorSans(String manufacturer, String modelPrefix, String[] families, String[] mediumFamilies, String[] fileNames) {
            this.manufacturer = manufacturer;
            this.modelPrefix = modelPrefix;
            this.families = families;
            this.mediumFamilies = mediumFamilies;
            this.fileNames = fileNames;
        }

        boolean matchesDevice() {
            if (!manufacturer.equalsIgnoreCase(Build.MANUFACTURER)) {
                return false;
            }
            return modelPrefix == null || Build.MODEL != null && Build.MODEL.toLowerCase(Locale.US).startsWith(modelPrefix);
        }
    }

    private static void resolveVendorSans() {
        if (vendorSansResolved) {
            return;
        }
        synchronized (FontUtils.class) {
            if (vendorSansResolved) {
                return;
            }
            if (hasSimilarMetrics(SYSTEM_SANS, getFontFromAssets(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR))) {
                VendorSans vendor = null;
                for (VendorSans candidate : VENDOR_SANS) {
                    if (candidate.matchesDevice()) {
                        vendor = candidate;
                        break;
                    }
                }
                Typeface regular = findDistinctFamily(SYSTEM_SANS, getSystemFontFamily(CONFIG_BODY_FONT));
                boolean fromConfig = regular != null;
                if (regular == null && vendor != null) {
                    regular = findDistinctFamily(SYSTEM_SANS, vendor.families);
                    if (regular == null && vendor.fileNames != null && Build.VERSION.SDK_INT >= 29) {
                        File file = findSystemFontFile(vendor.fileNames);
                        if (file != null) {
                            regular = Typeface.createFromFile(file);
                            FileLog.d("vendor sans file = " + file.getAbsolutePath());
                        }
                    }
                }
                if (regular != null) {
                    Typeface medium = vendor != null ? findDistinctFamily(SYSTEM_SANS, vendor.mediumFamilies) : null;
                    if (medium == null && fromConfig) {
                        medium = findDistinctFamily(regular, getSystemFontFamily(CONFIG_BODY_FONT_MEDIUM));
                    }
                    vendorSans = regular;
                    vendorSansMedium = medium;
                }
            }
            vendorSansResolved = true;
        }
    }

    private static String getSystemFontFamily(String config) {
        try {
            Resources resources = Resources.getSystem();
            int id = resources.getIdentifier(config, "string", "android");
            if (id != 0) {
                String family = resources.getString(id);
                if (!TextUtils.isEmpty(family) && !family.startsWith(SANS_SERIF)) {
                    return family;
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return null;
    }

    private static Typeface findDistinctFamily(Typeface reference, String... families) {
        if (families == null) {
            return null;
        }
        for (String family : families) {
            if (family == null) {
                continue;
            }
            Typeface typeface = Typeface.create(family, Typeface.NORMAL);
            if (typeface != Typeface.DEFAULT && rendersDifferently(typeface, reference, VENDOR_TEST_TEXT)) {
                FileLog.d("vendor sans family = " + family);
                return typeface;
            }
        }
        return null;
    }

    private static boolean hasSimilarMetrics(Typeface typeface1, Typeface typeface2) {
        Paint paint = new Paint();
        paint.setTextSize(100);

        float[] widths1 = new float[ROBOTO_METRICS_TEST_TEXT.length()];
        float[] widths2 = new float[ROBOTO_METRICS_TEST_TEXT.length()];

        paint.setTypeface(typeface1);
        paint.getTextWidths(ROBOTO_METRICS_TEST_TEXT, widths1);
        paint.setTypeface(typeface2);
        paint.getTextWidths(ROBOTO_METRICS_TEST_TEXT, widths2);

        for (int i = 0; i < widths1.length; i++) {
            if (widths2[i] == 0 ||
                    Math.abs(widths1[i] - widths2[i]) / widths2[i] > ROBOTO_METRICS_MAX_DIFFERENCE) {
                return false;
            }
        }
        return true;
    }

    private static Typeface getBaseSystemTypeface() {
        resolveVendorSans();
        return vendorSans != null ? vendorSans : SYSTEM_SANS;
    }

    private static Typeface getVendorSansMedium() {
        resolveVendorSans();
        return vendorSansMedium;
    }

    private static Typeface createWeightedSansTypeface(int weight, boolean italic) {
        if (weight >= WEIGHT_MEDIUM && weight < WEIGHT_BOLD) {
            var medium = getVendorSansMedium();
            if (medium != null) {
                if (italic) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        return Typeface.create(medium, weight, true);
                    } else {
                        return Typeface.create(medium, Typeface.ITALIC);
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    return Typeface.create(medium, weight, false);
                }
                return medium;
            }
        }

        Typeface base = getBaseSystemTypeface();
        Typeface result;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            result = Typeface.create(base, weight, italic);
        } else if (weight >= WEIGHT_BOLD) {
            result = Typeface.create(base, italic ? Typeface.BOLD_ITALIC : Typeface.BOLD);
        } else if (italic) {
            result = Typeface.create(base, Typeface.ITALIC);
        } else {
            result = base;
        }
        if (base == SYSTEM_SANS) {
            setOplusSystemTypeface(result, true);
        }
        return result;
    }

    private static Typeface createSystemStyled(Typeface family, int style) {
        Typeface typeface = Typeface.create(family, style);
        if (family == SYSTEM_SANS || family == SYSTEM_SANS_MEDIUM || family == SYSTEM_SANS_BLACK || family == SYSTEM_SANS_CONDENSED) {
            setOplusSystemTypeface(typeface, true);
        }
        return typeface;
    }

    private static Typeface resolveSansTypeface(int weight, boolean italic) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface weighted = createWeightedSansTypeface(weight, italic);
            if (weight == WEIGHT_NORMAL || differsFromRegular(weighted, italic)) {
                return weighted;
            }
        }

        Typeface base = getBaseSystemTypeface();

        if (weight >= WEIGHT_EXTRA_BOLD) {
            Typeface black = createSystemStyled(SYSTEM_SANS_BLACK, italic ? Typeface.ITALIC : Typeface.NORMAL);
            if (differsFromRegular(black, italic)) {
                return black;
            }
            return createSystemStyled(base, italic ? Typeface.BOLD_ITALIC : Typeface.BOLD);
        }

        if (weight >= WEIGHT_MEDIUM) {
            if (weight < WEIGHT_BOLD) {
                var titleMedium = getVendorSansMedium();
                if (titleMedium != null) {
                    if (differsFromRegular(titleMedium, italic)) {
                        return titleMedium;
                    }
                }
            }
            Typeface medium = createSystemStyled(SYSTEM_SANS_MEDIUM, italic ? Typeface.ITALIC : Typeface.NORMAL);
            if (differsFromRegular(medium, italic)) {
                return medium;
            }
            return createSystemStyled(base, italic ? Typeface.BOLD_ITALIC : Typeface.BOLD);
        }

        return createSystemStyled(base, italic ? Typeface.ITALIC : Typeface.NORMAL);
    }

    public static Typeface getSystemTypeface(String assetPath) {
        return switch (assetPath) {
            case AndroidUtilities.TYPEFACE_ROBOTO_MONO -> Typeface.MONOSPACE;
            case AndroidUtilities.TYPEFACE_ROBOTO_CONDENSED_BOLD ->
                    createSystemStyled(SYSTEM_SANS_CONDENSED, Typeface.BOLD);
            case AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM_ITALIC ->
                    resolveSansTypeface(WEIGHT_MEDIUM, true);
            case AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM ->
                    resolveSansTypeface(WEIGHT_MEDIUM, false);
            case AndroidUtilities.TYPEFACE_ROBOTO_ITALIC ->
                    resolveSansTypeface(WEIGHT_NORMAL, true);
            case AndroidUtilities.TYPEFACE_ROBOTO_REGULAR ->
                    resolveSansTypeface(WEIGHT_NORMAL, false);
            case AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD ->
                    resolveSansTypeface(WEIGHT_EXTRA_BOLD, false);
            default -> null;
        };
    }

    public static Typeface getSystemPreviewTypeface(String assetPath) {
        if (AndroidUtilities.TYPEFACE_ROBOTO_REGULAR.equals(assetPath)) {
            Typeface cached = systemPreviewRegular;
            if (cached != null) {
                return cached;
            }
            cached = getSystemTypeface(assetPath);
            systemPreviewRegular = cached;
            return cached;
        }
        if (AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM.equals(assetPath)) {
            Typeface cached = systemPreviewMedium;
            if (cached != null) {
                return cached;
            }
            cached = getSystemTypeface(assetPath);
            systemPreviewMedium = cached;
            return cached;
        }
        return getSystemTypeface(assetPath);
    }

    public static File getSystemEmojiFontPath() {
        File fontFile;

        if (Build.VERSION.SDK_INT >= 29) {
            fontFile = getFontFromSystemApi();
            if (fontFile != null) return fontFile;
        }

        fontFile = getFontFallback();
        if (fontFile != null) return fontFile;

        return getFontFromFontsXml();
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    private static File findSystemFontFile(String[] names) {
        try {
            for (Font font : SystemFonts.getAvailableFonts()) {
                File file = font.getFile();
                if (file != null) {
                    String name = file.getName().toLowerCase(Locale.ROOT);
                    if (name.contains("medium") || name.contains("bold") || name.contains("italic") || name.contains("condensed")) {
                        continue;
                    }
                    for (String candidate : names) {
                        if (name.contains(candidate)) {
                            return file;
                        }
                    }
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return null;
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    private static File getFontFromSystemApi() {
        try {
            File fallbackEmoji = null;
            for (Font font : SystemFonts.getAvailableFonts()) {
                File file = font.getFile();
                if (file != null) {
                    String name = file.getName().toLowerCase(Locale.ROOT);

                    if (name.contains("samsungcoloremoji")) {
                        return file;
                    }

                    if (fallbackEmoji == null && name.contains("emoji")) {
                        fallbackEmoji = file;
                    }
                }
            }
            return fallbackEmoji;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    private static File getFontFallback() {
        String[] fallbackFonts = {
                "/system/fonts/SamsungColorEmoji.ttf", // Samsung
                "/system/fonts/NotoColorEmoji.ttf",    // AOSP
                "/system/fonts/AndroidEmoji.ttf"       // Legacy
        };

        for (String path : fallbackFonts) {
            File fallbackFile = new File(path);
            if (fallbackFile.exists()) {
                FileLog.d("emoji font file fallback = " + path);
                return fallbackFile;
            }
        }
        return null;
    }

    private static File getFontFromFontsXml() {
        try (var br = new BufferedReader(new FileReader("/system/etc/fonts.xml"))) {
            String line;
            var ignored = false;
            while ((line = br.readLine()) != null) {
                var trimmed = line.trim();
                if (trimmed.startsWith("<family") && trimmed.contains("ignore=\"true\"")) {
                    ignored = true;
                } else if (trimmed.startsWith("</family>")) {
                    ignored = false;
                } else if (trimmed.startsWith("<font") && !ignored) {
                    int start = trimmed.indexOf(">");
                    int end = trimmed.indexOf("<", 1);
                    if (start > 0 && end > 0) {
                        var fontName = trimmed.substring(start + 1, end);
                        if (fontName.toLowerCase(Locale.ROOT).contains("emoji")) {
                            File file = new File("/system/fonts/" + fontName);
                            if (file.exists()) {
                                FileLog.d("emoji font file fonts.xml = " + fontName);
                                return file;
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return null;
    }

    public static Typeface getSystemEmojiTypeface() {
        if (!loadSystemEmojiFailed && systemEmojiTypeface == null) {
            var font = getSystemEmojiFontPath();
            if (font != null) {
                systemEmojiTypeface = Typeface.createFromFile(font);
            }
            if (systemEmojiTypeface == null) {
                loadSystemEmojiFailed = true;
            }
        }
        return systemEmojiTypeface;
    }

    public static Typeface getFontFromAssets(String assetPath) {
        Typeface t;
        if (Build.VERSION.SDK_INT >= 26) {
            Typeface.Builder builder = new Typeface.Builder(ApplicationLoader.applicationContext.getAssets(), assetPath);
            if (assetPath.contains("medium")) {
                builder.setWeight(700);
            }
            if (assetPath.contains("italic")) {
                builder.setItalic(true);
            }
            t = builder.build();
        } else {
            t = Typeface.createFromAsset(ApplicationLoader.applicationContext.getAssets(), assetPath);
        }
        return t;
    }

    public static Typeface resolveTypeface(String assetPath) {
        Typeface typeface = switch (ExteraConfig.getFontMode()) {
            case CUSTOM -> CustomFonts.getTypeface(assetPath);
            case SYSTEM -> getSystemTypeface(assetPath);
            default -> null;
        };
        return typeface != null ? typeface : getFontFromAssets(assetPath);
    }

    public static void applyDefaultTypeface() {
        boolean system = ExteraConfig.getFontMode() == FontMode.SYSTEM;
        if (hasOplusFontOverride()) {
            if (system) {
                setOplusFontReplacement(true);
            }
            if (system || systemPreviewRegular == null) {
                captureOplusSystemPreviews();
            }
            if (!system) {
                setOplusFontReplacement(false);
            }
        }
        mediumWeightSupported = null;
        italicSupported = null;
        if (system) {
            restoreSystemTypefaces();
        }
        Typeface regular = resolvePending(AndroidUtilities.regular());
        if (system && vendorSans == null) {
            return;
        }
        Typeface medium = resolvePending(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM));
        if (regular == null || medium == null) {
            return;
        }
        Typeface bold, italic, boldItalic;
        if (system) {
            bold = Typeface.create(regular, Typeface.BOLD);
            italic = Typeface.create(regular, Typeface.ITALIC);
            boldItalic = Typeface.create(regular, Typeface.BOLD_ITALIC);
            setOplusSystemTypeface(bold, true);
            setOplusSystemTypeface(italic, true);
            setOplusSystemTypeface(boldItalic, true);
        } else {
            bold = medium;
            italic = resolvePending(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_ITALIC));
            boldItalic = resolvePending(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM_ITALIC));
        }
        applyTypefaces(regular, medium, bold, italic, boldItalic, system);
    }

    private static final class SystemTypefaces {
        final Method setDefault;
        final Typeface defaultTypeface;
        final Typeface regular = resolvePending(Typeface.DEFAULT);
        final Typeface bold = resolvePending(Typeface.DEFAULT_BOLD);
        final Typeface sans = resolvePending(Typeface.SANS_SERIF);
        final boolean defaultWasOplus = isOplusSystemTypeface(Typeface.DEFAULT);
        final boolean boldWasOplus = isOplusSystemTypeface(Typeface.DEFAULT_BOLD);
        final boolean sansWasOplus = isOplusSystemTypeface(Typeface.SANS_SERIF);
        final Field defaultsField;
        final Typeface[] defaults;
        final Typeface sansFamily;
        final boolean sansFamilyWasOplus;
        final Typeface mediumFamily;

        SystemTypefaces() throws ReflectiveOperationException {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                setDefault = HiddenApiBypass.getDeclaredMethod(Typeface.class, "setDefault", Typeface.class);
            } else {
                setDefault = Typeface.class.getDeclaredMethod("setDefault", Typeface.class);
            }
            setDefault.setAccessible(true);
            Typeface originalDefault = Typeface.DEFAULT;
            Field field = findStaticField(Typeface.class, "sDefaultTypeface");
            if (field != null) {
                try {
                    originalDefault = (Typeface) field.get(null);
                } catch (ReflectiveOperationException | SecurityException ignored) {
                }
            }
            defaultTypeface = originalDefault;
            Field sDefaultsField = null;
            try {
                sDefaultsField = Typeface.class.getDeclaredField("sDefaults");
                sDefaultsField.setAccessible(true);
            } catch (ReflectiveOperationException | SecurityException ignored) {
                sDefaultsField = findStaticField(Typeface.class, "sDefaults");
            }
            Typeface[] originalDefaults = null;
            if (sDefaultsField != null) {
                try {
                    originalDefaults = (Typeface[]) sDefaultsField.get(null);
                } catch (ReflectiveOperationException | SecurityException ignored) {
                    sDefaultsField = null;
                }
            }
            defaultsField = sDefaultsField;
            defaults = originalDefaults;
            Map<String, Typeface> families = getSystemFamilies();
            Typeface systemSans = families.get(SANS_SERIF);
            sansFamily = resolvePending(systemSans);
            sansFamilyWasOplus = isOplusSystemTypeface(systemSans);
            mediumFamily = families.get(SANS_SERIF_MEDIUM);
        }
    }

    private static synchronized void applyTypefaces(Typeface regular, Typeface medium, Typeface bold, Typeface italic, Typeface boldItalic, boolean system) {
        try {
            if (systemTypefaces == null) {
                systemTypefaces = new SystemTypefaces();
            }
            systemTypefaces.setDefault.invoke(null, regular);
            Typeface defaultTypeface = setStaticTypeface("DEFAULT", regular);
            Typeface defaultBold = setStaticTypeface("DEFAULT_BOLD", bold);
            Typeface sansSerif = setStaticTypeface("SANS_SERIF", regular);
            setOplusSystemTypeface(defaultTypeface, system);
            setOplusSystemTypeface(defaultBold, system);
            setOplusSystemTypeface(sansSerif, system);
            if (systemTypefaces.defaultsField != null) {
                systemTypefaces.defaultsField.set(null, new Typeface[]{defaultTypeface, defaultBold, italic, boldItalic});
            }
            setSansFamilies(regular, medium, system);
        } catch (Throwable e) {
            FileLog.e(e);
            restoreSystemTypefaces();
        }
    }

    private static synchronized void restoreSystemTypefaces() {
        SystemTypefaces original = systemTypefaces;
        if (original == null) {
            return;
        }
        try {
            Typeface defaultTypeface = setStaticTypeface("DEFAULT", original.regular);
            Typeface defaultBold = setStaticTypeface("DEFAULT_BOLD", original.bold);
            Typeface sansSerif = setStaticTypeface("SANS_SERIF", original.sans);
            setOplusSystemTypeface(defaultTypeface, original.defaultWasOplus);
            setOplusSystemTypeface(defaultBold, original.boldWasOplus);
            setOplusSystemTypeface(sansSerif, original.sansWasOplus);
            original.setDefault.invoke(null, original.defaultTypeface);
            if (original.defaultsField != null && original.defaultsField.get(null) != original.defaults) {
                original.defaultsField.set(null, original.defaults);
            }
            setSansFamilies(original.sansFamily, original.mediumFamily, original.sansFamilyWasOplus);
            systemTypefaces = null;
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static synchronized String getSystemFallbackFamily() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return null;
        }
        if (!systemFallbackChecked) {
            systemFallbackChecked = true;
            try {
                putSystemFamily(SYSTEM_FALLBACK_FAMILY, SYSTEM_SANS);
                systemFallbackRegistered = true;
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
        return systemFallbackRegistered ? SYSTEM_FALLBACK_FAMILY : null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Typeface> getSystemFamilies() throws ReflectiveOperationException {
        Field fontMap = Typeface.class.getDeclaredField("sSystemFontMap");
        fontMap.setAccessible(true);
        return (Map<String, Typeface>) fontMap.get(null);
    }

    private static void setSansFamilies(Typeface regular, Typeface medium, boolean oplusSystem) throws ReflectiveOperationException {
        Typeface systemSans = getSystemFamilies().get(SANS_SERIF);
        if (!setPending(systemSans, regular)) {
            putSystemFamily(SANS_SERIF, regular);
        } else {
            setOplusSystemTypeface(systemSans, oplusSystem);
        }
        putSystemFamily(SANS_SERIF_MEDIUM, medium);
    }

    private static void putSystemFamily(String name, Typeface typeface) throws ReflectiveOperationException {
        Map<String, Typeface> families = getSystemFamilies();
        if (families.get(name) == typeface) {
            return;
        }
        try {
            families.compute(name, (key, previous) -> typeface);
        } catch (UnsupportedOperationException e) {
            families = new HashMap<>(families);
            families.compute(name, (key, previous) -> typeface);
            Field fontMap = Typeface.class.getDeclaredField("sSystemFontMap");
            fontMap.setAccessible(true);
            fontMap.set(null, families);
        }
    }

    private static Typeface setStaticTypeface(String name, Typeface typeface) throws ReflectiveOperationException {
        Field field = Typeface.class.getDeclaredField(name);
        Typeface current = (Typeface) field.get(null);
        if (setPending(current, typeface)) {
            return current;
        }
        if (current == typeface) {
            return current;
        }
        field.setAccessible(true);
        field.set(null, typeface);
        return typeface;
    }

    private static Field findInstanceField(Class<?> clazz, String name, int minSdk) {
        if (Build.VERSION.SDK_INT < minSdk) {
            return null;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                for (Field field : HiddenApiBypass.getInstanceFields(clazz)) {
                    if (name.equals(field.getName())) {
                        field.setAccessible(true);
                        return field;
                    }
                }
            } else {
                Field field = clazz.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Field findStaticField(Class<?> clazz, String name) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                for (Field field : HiddenApiBypass.getStaticFields(clazz)) {
                    if (name.equals(field.getName())) {
                        field.setAccessible(true);
                        return field;
                    }
                }
            } else {
                Field field = clazz.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Class<?> findOplusFontClass() {
        for (String name : new String[]{"com.oplus.util.OplusBaseFontUtils", "com.oplus.util.OplusFontUtils"}) {
            try {
                return Class.forName(name);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Field findOplusFontField(String name) {
        return OPLUS_FONT_UTILS != null ? findStaticField(OPLUS_FONT_UTILS, name) : null;
    }

    private static Class<?> resolveFieldType(Field field) {
        Class<?> type = field.getType();
        ClassLoader loader = field.getDeclaringClass().getClassLoader();
        if (!type.isPrimitive() && type.getClassLoader() != loader) {
            try {
                return Class.forName(type.getName(), false, loader);
            } catch (ClassNotFoundException ignored) {
            }
        }
        return type;
    }

    private static Method findTypefaceExtMethod(String name, Class<?>... parameterTypes) {
        if (TYPEFACE_EXT == null) {
            return null;
        }
        Class<?> extType = resolveFieldType(TYPEFACE_EXT);
        try {
            Method method = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? HiddenApiBypass.getDeclaredMethod(extType, name, parameterTypes)
                    : extType.getDeclaredMethod(name, parameterTypes);
            method.setAccessible(true);
            return method;
        } catch (Throwable ignored) {
            try {
                Method method = extType.getMethod(name, parameterTypes);
                method.setAccessible(true);
                return method;
            } catch (Throwable ignored2) {
                return null;
            }
        }
    }

    private static Typeface resolveSystemFamily(String family) {
        Typeface created = Typeface.create(family, Typeface.NORMAL);
        Typeface resolved = resolvePending(created);
        if (resolved != created && isOplusSystemTypeface(created)) {
            setOplusSystemTypeface(resolved, true);
        }
        return resolved;
    }

    private static boolean hasOplusFontOverride() {
        return OPLUS_REPLACE_FONT != null || OPLUS_CHECK_CTS != null;
    }

    private static void setOplusFontReplacement(boolean enabled) {
        try {
            if (OPLUS_REPLACE_FONT != null) {
                OPLUS_REPLACE_FONT.setBoolean(null, enabled);
            }
            if (OPLUS_CHECK_CTS != null) {
                OPLUS_CHECK_CTS.setBoolean(null, !enabled);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private static boolean isOplusFlipFontUsed() {
        if (OPLUS_FLIP_FONT_USED == null) {
            return false;
        }
        try {
            return OPLUS_FLIP_FONT_USED.getBoolean(null);
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    private static void captureOplusSystemPreviews() {
        Paint paint = new Paint();
        paint.setTypeface(SYSTEM_SANS);
        Typeface regular = paint.getTypeface();
        Typeface mediumSource = isOplusFlipFontUsed()
                ? createSystemStyled(SYSTEM_SANS, Typeface.BOLD)
                : SYSTEM_SANS_MEDIUM;
        paint.setTypeface(mediumSource);
        Typeface medium = paint.getTypeface();
        if (regular != null) {
            systemPreviewRegular = regular;
        }
        if (medium != null) {
            systemPreviewMedium = medium;
        }
    }

    private static boolean isOplusSystemTypeface(Typeface typeface) {
        if (TYPEFACE_EXT == null || TYPEFACE_EXT_IS_SYSTEM == null || typeface == null) {
            return false;
        }
        try {
            Object ext = TYPEFACE_EXT.get(typeface);
            return ext != null && Boolean.TRUE.equals(TYPEFACE_EXT_IS_SYSTEM.invoke(ext));
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    private static void setOplusSystemTypeface(Typeface typeface, boolean system) {
        if (TYPEFACE_EXT == null || TYPEFACE_EXT_SET_SYSTEM == null || typeface == null) {
            return;
        }
        try {
            Object ext = TYPEFACE_EXT.get(typeface);
            if (ext != null) {
                TYPEFACE_EXT_SET_SYSTEM.invoke(ext, system);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static AtomicReference<Typeface> getPending(Typeface typeface) {
        if (PENDING_TYPEFACE == null || typeface == null) {
            return null;
        }
        try {
            return (AtomicReference<Typeface>) PENDING_TYPEFACE.get(typeface);
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private static Typeface resolvePending(Typeface typeface) {
        AtomicReference<Typeface> pending = getPending(typeface);
        Typeface target = pending != null ? pending.get() : null;
        return target != null ? target : typeface;
    }

    private static boolean setPending(Typeface placeholder, Typeface typeface) {
        AtomicReference<Typeface> pending = getPending(placeholder);
        if (pending == null) {
            return false;
        }
        pending.set(placeholder == typeface ? null : typeface);
        return true;
    }
}
