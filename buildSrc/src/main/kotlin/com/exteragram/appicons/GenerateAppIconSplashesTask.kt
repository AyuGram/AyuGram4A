package com.exteragram.appicons

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.util.Locale

abstract class GenerateAppIconSplashesTask : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceDir: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val ayuSplashTemplate: RegularFileProperty

    @get:Input
    abstract val registryPackage: Property<String>

    @get:Input
    abstract val resourcePackage: Property<String>

    @get:OutputDirectory
    abstract val resDir: DirectoryProperty

    @get:OutputDirectory
    abstract val javaDir: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val monochromeDrawables: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val splashForegrounds: ConfigurableFileCollection

    @TaskAction
    fun generate() {
        val res = resDir.get().asFile
        val java = javaDir.get().asFile
        res.deleteRecursively()
        java.deleteRecursively()

        val allIcons = AppIconsSpec.parse(sourceDir.get().asFile)
        val ayuIcons = allIcons.filter { AyuSplash.applies(it) }
        val icons = allIcons.filter { it !in ayuIcons && splashLayers(it) != null }

        val drawables = File(res, "drawable-v31")
        drawables.mkdirs()
        val ayuTemplate = ayuSplashTemplate.get().asFile.readText()
        for (icon in ayuIcons) {
            File(drawables, drawableName(icon) + ".xml").writeText(AyuSplash.render(icon, ayuTemplate))
        }
        for (icon in icons) {
            val (background, foreground) = splashLayers(icon)!!
            File(drawables, drawableName(icon) + ".xml").writeText(animation(background, foreground))
        }

        val defaultGlyph = allIcons.firstOrNull { it.id == DEFAULT_ID }?.let { monochromeName(it) }
        val glyphs = LinkedHashMap<String, String>()
        val themedIcons = LinkedHashMap<String, String>()
        for (icon in allIcons) {
            val glyph = monochromeName(icon) ?: continue
            if (glyph == defaultGlyph) continue
            if (glyph !in glyphs) {
                glyphs[glyph] = findVector(icon, glyph)
            }
            themedIcons[icon.id] = glyph
        }
        for ((glyph, vector) in glyphs) {
            File(drawables, themedGlyphName(glyph) + ".xml").writeText(tintedVector(vector))
            File(drawables, themedDrawableName(glyph) + ".xml")
                .writeText(animation("@color/$THEMED_BACKGROUND", "@drawable/${themedGlyphName(glyph)}"))
        }

        writeFadeColors(File(res, "color-v31"))
        writeStyles(ayuIcons, icons, glyphs.keys, File(res, "values-v31/appicon_splashes.xml"))
        writeRegistry(ayuIcons + icons, themedIcons, java)
    }

    private fun monochromeName(icon: Icon): String? {
        val reference = icon.reference(icon.monochrome, "monochrome") ?: return null
        if (!reference.startsWith("@drawable/")) return null
        return reference.removePrefix("@drawable/")
    }

    private fun findVector(icon: Icon, name: String): String {
        val file = monochromeDrawables.files.firstOrNull { it.name == "$name.xml" }
            ?: throw GradleException("${icon.id}: monochrome @drawable/$name is not among the splash inputs")
        val text = file.readText()
        if (!text.contains("<vector")) {
            throw GradleException("${icon.id}: monochrome @drawable/$name is not a vector")
        }
        return text
    }

    private fun tintedVector(vector: String): String {
        val text = vector.replace(Regex("\\s+android:tint=\"[^\"]*\""), "")
        return text.replaceFirst("<vector", "<vector android:tint=\"@color/$THEMED_GLYPH\"")
    }

    private fun splashLayers(icon: Icon): Pair<String, String>? {
        val background = icon.reference(icon.background, "background") ?: return null
        val foreground = icon.reference(icon.foreground, "foreground") ?: return null
        if (!background.startsWith("@color/") && !background.startsWith("@mipmap/")) return null
        if (!foreground.startsWith("@mipmap/")) return null
        return background to splashForeground(foreground)
    }

    private fun animation(background: String, foreground: String): String {
        val builder = StringBuilder()
        builder.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        builder.append("<!-- Generated by generateAppIconSplashes from appicons/icons.json. Do not edit. -->\n")
        builder.append("<animation-list xmlns:android=\"http://schemas.android.com/apk/res/android\"\n")
        builder.append("    android:oneshot=\"true\">\n\n")
        builder.append("    <item android:duration=\"$START_DELAY\">\n")
        builder.append("        <color android:color=\"@android:color/transparent\" />\n")
        builder.append("    </item>\n\n")

        var elapsed = 0
        for (frame in 1..FRAMES) {
            val end = Math.round(DURATION.toDouble() * frame / FRAMES).toInt()
            val progress = fastOutSlowIn(frame.toDouble() / FRAMES)
            val circle = lerp(CIRCLE_FROM, 1.0, progress)
            val glyph = lerp(GLYPH_FROM, 1.0, progress)

            builder.append("    <item android:duration=\"${end - elapsed}\">\n")
            builder.append("        <layer-list android:paddingMode=\"stack\">\n")
            appendBackground(builder, background, circle)
            builder.append("            <item>\n")
            builder.append("                <inset\n")
            builder.append("                    android:drawable=\"$foreground\"\n")
            builder.append("                    android:inset=\"${percent((1.0 - glyph) / 2.0)}\" />\n")
            builder.append("            </item>\n")
            builder.append("            <item>\n")
            builder.append("                <shape\n")
            builder.append("                    android:innerRadiusRatio=\"${number(2.0 / (ICON_FRACTION * circle))}\"\n")
            builder.append("                    android:shape=\"ring\"\n")
            builder.append("                    android:thicknessRatio=\"${number(1.0 / MASK_THICKNESS)}\"\n")
            builder.append("                    android:useLevel=\"false\">\n")
            builder.append("                    <solid android:color=\"?android:attr/windowSplashScreenBackground\" />\n")
            builder.append("                </shape>\n")
            builder.append("            </item>\n")
            if (progress < 1.0) {
                builder.append("            <item>\n")
                builder.append("                <shape>\n")
                builder.append("                    <solid android:color=\"@color/${fadeColorName(frame)}\" />\n")
                builder.append("                </shape>\n")
                builder.append("            </item>\n")
            }
            builder.append("        </layer-list>\n")
            builder.append("    </item>\n\n")
            elapsed = end
        }
        builder.append("</animation-list>\n")
        return builder.toString()
    }

    private fun appendBackground(builder: StringBuilder, background: String, circle: Double) {
        if (background.startsWith("@color/")) {
            builder.append("            <item>\n")
            builder.append("                <inset android:inset=\"${percent((1.0 - ICON_FRACTION * circle) / 2.0)}\">\n")
            builder.append("                    <shape android:shape=\"oval\">\n")
            builder.append("                        <solid android:color=\"$background\" />\n")
            builder.append("                    </shape>\n")
            builder.append("                </inset>\n")
            builder.append("            </item>\n")
            return
        }
        builder.append("            <item>\n")
        builder.append("                <inset\n")
        builder.append("                    android:drawable=\"$background\"\n")
        builder.append("                    android:inset=\"${percent((1.0 - circle) / 2.0)}\" />\n")
        builder.append("            </item>\n")
    }

    private fun writeFadeColors(target: File) {
        target.mkdirs()
        for (frame in 1..FRAMES) {
            val progress = fastOutSlowIn(frame.toDouble() / FRAMES)
            if (progress >= 1.0) {
                continue
            }
            val builder = StringBuilder()
            builder.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
            builder.append("<!-- Generated by generateAppIconSplashes from appicons/icons.json. Do not edit. -->\n")
            builder.append("<selector xmlns:android=\"http://schemas.android.com/apk/res/android\">\n")
            builder.append("    <item\n")
            builder.append("        android:alpha=\"${number(1.0 - progress)}\"\n")
            builder.append("        android:color=\"?android:attr/windowSplashScreenBackground\" />\n")
            builder.append("</selector>\n")
            File(target, fadeColorName(frame) + ".xml").writeText(builder.toString())
        }
    }

    private fun writeStyles(ayuIcons: List<Icon>, icons: List<Icon>, glyphs: Collection<String>, target: File) {
        target.parentFile.mkdirs()
        val builder = StringBuilder()
        builder.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        builder.append("<!-- Generated by generateAppIconSplashes from appicons/icons.json. Do not edit. -->\n")
        builder.append("<resources>\n\n")
        ayuIcons.forEach { icon ->
            appendStyle(builder, styleName(icon), drawableName(icon), "@integer/splash_screen_duration")
        }
        icons.forEach { icon ->
            appendStyle(builder, styleName(icon), drawableName(icon), "${START_DELAY + DURATION}")
        }
        glyphs.forEach { glyph ->
            appendStyle(builder, themedStyleName(glyph), themedDrawableName(glyph), "${START_DELAY + DURATION}")
        }
        builder.append("</resources>\n")
        target.writeText(builder.toString())
    }

    private fun appendStyle(builder: StringBuilder, name: String, drawable: String, duration: String) {
        builder.append("    <style name=\"$name\" parent=\"Theme.TMessages.Start\">\n")
        builder.append("        <item name=\"android:windowSplashScreenAnimatedIcon\">@drawable/$drawable</item>\n")
        builder.append("        <item name=\"android:windowSplashScreenAnimationDuration\">$duration</item>\n")
        builder.append("        <item name=\"android:windowSplashScreenBehavior\">icon_preferred</item>\n")
        builder.append("    </style>\n\n")
    }

    private fun writeRegistry(icons: List<Icon>, themedIcons: Map<String, String>, root: File) {
        val pkg = registryPackage.get()
        val target = File(root, pkg.replace('.', '/') + "/GeneratedAppIconSplashes.java")
        target.parentFile.mkdirs()
        val builder = StringBuilder()
        builder.append("package ").append(pkg).append(";\n\n")
        builder.append("import ").append(resourcePackage.get()).append(".R;\n\n")
        builder.append("/** Generated by generateAppIconSplashes from appicons/icons.json. Do not edit. */\n")
        builder.append("public final class GeneratedAppIconSplashes {\n\n")
        builder.append("    private GeneratedAppIconSplashes() {\n    }\n\n")
        builder.append("    public static int getTheme(String id) {\n")
        builder.append("        switch (id) {\n")
        icons.forEach { icon ->
            builder.append("            case \"${icon.id}\":\n")
            builder.append("                return R.style.${styleName(icon).replace('.', '_')};\n")
        }
        builder.append("            default:\n")
        builder.append("                return 0;\n")
        builder.append("        }\n")
        builder.append("    }\n\n")
        builder.append("    public static int getThemedTheme(String id) {\n")
        builder.append("        switch (id) {\n")
        themedIcons.forEach { (id, glyph) ->
            builder.append("            case \"$id\":\n")
            builder.append("                return R.style.${themedStyleName(glyph).replace('.', '_')};\n")
        }
        builder.append("            default:\n")
        builder.append("                return 0;\n")
        builder.append("        }\n")
        builder.append("    }\n")
        builder.append("}\n")
        target.writeText(builder.toString())
    }

    private fun drawableName(icon: Icon): String = "splash_${icon.resource}"

    private fun styleName(icon: Icon): String = "Theme.TMessages.Start.Splash_${icon.id}"

    private fun themedGlyphName(glyph: String): String = "splash_themed_glyph_$glyph"

    private fun themedDrawableName(glyph: String): String = "splash_themed_$glyph"

    private fun themedStyleName(glyph: String): String = "Theme.TMessages.Start.SplashThemed_$glyph"

    private fun splashForeground(foreground: String): String {
        val name = foreground.removePrefix("@mipmap/") + SPLASH_SUFFIX
        if (splashForegrounds.files.none { it.name == "$name.webp" }) {
            return foreground
        }
        return "@drawable/$name"
    }

    private fun fadeColorName(frame: Int): String = "splash_fade_$frame"

    private fun lerp(from: Double, to: Double, progress: Double): Double = from + (to - from) * progress

    private fun percent(value: Double): String = number(value * 100.0) + "%"

    private fun number(value: Double): String = String.format(Locale.US, "%.3f", value).trimEnd('0').trimEnd('.').ifEmpty { "0" }

    private fun fastOutSlowIn(x: Double): Double {
        var low = 0.0
        var high = 1.0
        repeat(40) {
            val t = (low + high) / 2.0
            if (bezier(t, 0.4, 0.2) < x) low = t else high = t
        }
        return bezier((low + high) / 2.0, 0.0, 1.0)
    }

    private fun bezier(t: Double, p1: Double, p2: Double): Double {
        val u = 1.0 - t
        return 3.0 * u * u * t * p1 + 3.0 * u * t * t * p2 + t * t * t
    }

    private companion object {
        const val START_DELAY = 200
        const val DURATION = 400
        const val FRAMES = 48
        const val ICON_FRACTION = 2.0 / 3.0
        const val CIRCLE_FROM = 75.0 / 106.67
        const val GLYPH_FROM = 0.2814
        const val MASK_THICKNESS = 0.75
        const val DEFAULT_ID = "default"
        const val THEMED_BACKGROUND = "ic_background_monet"
        const val THEMED_GLYPH = "ic_foreground_monet"
    }
}
