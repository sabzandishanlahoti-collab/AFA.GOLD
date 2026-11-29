# Keep Android Keystore provider classes and platform APIs intact.
-keep class com.afa.gold.security.DeviceKeyIdentity { *; }
-keepattributes Signature,*Annotation*
-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable
