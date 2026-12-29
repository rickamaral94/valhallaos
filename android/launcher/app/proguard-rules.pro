# Nothing here is reached by reflection; names stay readable in crash logs.
-dontobfuscate
# Called by Android through a class R8 does not see (src/stubs).
-dontwarn android.media.audiopolicy.**
-keepclassmembers class * extends android.media.audiopolicy.AudioPolicy$AudioPolicyVolumeCallback { public void onVolumeAdjustment(int); }
