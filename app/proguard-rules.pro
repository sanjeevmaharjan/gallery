# Gallery release (R8) rules. Conservative: AndroidX/Compose consumer
# rules cover most of the framework surface; these guard the app's own
# reflection-adjacent pieces.
-keep class com.sanjeevmaharjan.gallery.MainActivity { *; }
# Enums are persisted by name in settings and iterated via entries.
-keepclassmembers enum com.sanjeevmaharjan.gallery.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public static final **[] $VALUES;
}
# EXIF parsing (androidx.exifinterface) — keep its public API.
-keep class androidx.exifinterface.media.** { *; }
# Keep source file/line info for readable crash traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
