# Build fails with "Unsupported class file major version 69"

Major version 69 = **Java 25**. This project's Gradle (8.14.3) only runs on Java 17–24,
so Gradle must be started with JDK 21 (or 17).

The project pins this in `gradle/gradle-daemon-jvm.properties` (`toolchainVersion=21`),
which recent Android Studio versions apply automatically.

If you still see the error:

1. **File → Settings → Build, Execution, Deployment → Build Tools → Gradle**
2. Set **Gradle JDK** to **jbr-21** (JetBrains Runtime 21; it lives in `~/.jdks/jbr-21…`).
   JDK 17 also works. Do *not* pick a Java 25 JDK or `JAVA_HOME` if that points to Java 25.
3. **Apply → OK**, then **File → Sync Project with Gradle Files**.

Building from a terminal? Point `JAVA_HOME` at JDK 21 first, e.g. on Windows:

    set JAVA_HOME=%USERPROFILE%\.jdks\jbr-21.0.11
    gradlew.bat assembleDebug
