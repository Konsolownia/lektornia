# Called from native code by name.
-keep class com.metallic.chiaki.lib.** { *; }
# Saved and read as JSON by field name.
-keep class pl.lektornia.app.console.PairedConsole { *; }
-keep class pl.lektornia.app.psn.PsnAccount$* { *; }
-keep class pl.lektornia.app.packs.** { <fields>; <init>(...); }
-keepattributes Signature
-keep class * extends com.google.gson.reflect.TypeToken
# ML Kit creates these by name. Its own rule keeps the classes, but R8 in AGP 9 then still drops their constructors,
# and text recognition crashes in the release build only.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
