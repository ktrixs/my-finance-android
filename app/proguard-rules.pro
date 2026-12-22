# Rules for the release build. Each library brings its own; these are for the ones that don't.

# Names stay readable: crash reports make sense without a mapping file, and WorkManager finds the jobs
# earlier versions scheduled, which it saves by class name.
-dontobfuscate

# JavaMail picks its IMAP classes and message readers by the names in its META-INF files.
-keep class com.sun.mail.** { *; }
-keep class com.sun.activation.** { *; }
-keep class javax.mail.** { *; }
-keep class javax.activation.** { *; }
-dontwarn com.sun.mail.**
-dontwarn javax.activation.**

# jsoup uses these when they are there; on Android they aren't.
-dontwarn com.google.re2j.**
-dontwarn org.jspecify.annotations.**
-dontwarn java.net.http.**
