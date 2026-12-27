# Keep WorkManager worker constructor referenced by class name
-keep class local.since.DueWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Keep BroadcastReceivers referenced in AndroidManifest.xml
-keep class local.since.Refresh { public <init>(); }
-keep class local.since.AlertAction { public <init>(); }
-keep class local.since.MainActivity { public <init>(); }
