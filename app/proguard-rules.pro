# Release builds go through R8, which removes code that's never used and makes the rest smaller.
# Zenith uses no reflection of its own, and its libraries bring the rules they need.

# Keep the real names of classes and functions, so a crash report from a release can be read as it
# is. It makes the APK less than 1% bigger. Line numbers still change; docs/Fixing-problems.md says
# how to get the real ones back.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
