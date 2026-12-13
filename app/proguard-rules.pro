# The release excludes graphics-path's pre-stripped native library. Prevent inlining
# and fail the build if any of its AndroidX callers become reachable.
-keep,allowshrinking class androidx.graphics.path.** { *; }
-checkdiscard class androidx.graphics.path.** { *; }
