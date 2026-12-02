# FocusCore ProGuard rules
# Keep native binding and data model classes (reflection / JSON serialization).
-keep class com.focuscore.core.** { *; }
-keep class com.focuscore.model.** { *; }

# Room builds its generated database implementation reflectively:
#   Class.forName("<Database>_Impl").newInstance()
# The bundled androidx.room consumer rule keeps the class, but R8 still strips
# the no-arg constructor, so WorkManager's database creation aborts the process
# during startup (androidx.startup -> WorkManagerInitializer -> WorkDatabase).
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
