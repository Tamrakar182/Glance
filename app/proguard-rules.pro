# Glance uses no reflection; the default optimize rules are sufficient.

# Crash records need line numbers. R8 also writes the id of the matching mapping.txt into them.
-keepattributes SourceFile,LineNumberTable
