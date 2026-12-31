# Debug deliverable does not shrink. Keep Gson DTO fields when enabling R8.
-keep class app.afterhours.data.BackupBundle { *; }
-keep class app.afterhours.data.**Entity { *; }
