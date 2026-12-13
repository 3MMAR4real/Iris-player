# Named only in the manifest, so R8 cannot see that the Cast framework creates it by reflection.
-keep class androidx.media3.cast.DefaultCastOptionsProvider { <init>(); }
