# Preserve line numbers and source filenames for clear stack traces
-keepattributes *Annotation*,SourceFile,LineNumberTable

# Keep Android entrypoints and OpenGL / Media3 interop classes
-keep class com.snxz.vplay.VPlayApplication { *; }
-keep class com.snxz.vplay.MainActivity { *; }
-keep class com.snxz.vplay.gl.VrRenderer { *; }
-keep class com.snxz.vplay.gl.VrGlSurfaceView { *; }
