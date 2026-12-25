# The library calls the bindings by name: the native methods of megaJNI, and the listeners it reports to (SWIG directors).
-keep class nz.mega.sdk.** { *; }
# Classes of MEGA's own app the library looks for when it is loaded, and does without.
-dontwarn mega.privacy.android.**
