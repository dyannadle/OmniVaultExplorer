# Keep AIDL classes and Shizuku UserService
-keep class com.omnivault.explorer.shizuku.** { *; }

# Keep Room entities & generated database implementations
-keep class com.omnivault.explorer.core.database.** { *; }
-keep class * extends androidx.room.RoomDatabase

# Keep Hilt generated classes
-dontwarn dagger.hilt.**
-dontwarn javax.annotation.**

# Keep network share clients using reflection/crypto providers (SMBJ, Commons-Net, JSch)
-keep class com.hierynomus.** { *; }
-keep class org.bouncycastle.** { *; }
-keep class com.jcraft.jsch.** { *; }
-dontwarn org.ietf.jgss.**
-dontwarn org.apache.commons.net.**
-dontwarn com.hierynomus.**
-dontwarn net.engio.**
