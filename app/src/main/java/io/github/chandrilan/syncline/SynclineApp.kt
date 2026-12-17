package io.github.chandrilan.syncline

import android.app.Activity
import android.app.Application
import android.os.Bundle
import io.github.chandrilan.syncline.activities.OnboardingActivity
import io.github.chandrilan.syncline.util.EdgeToEdgeCompat

class SynclineApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // Update checks were removed; drop the periodic job older versions may have queued.
        try {
            androidx.work.WorkManager.getInstance(this).cancelUniqueWork("TAG_REPEATING")
        } catch (e: Exception) {
            // WorkManager not ready: nothing to cancel.
        }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

            override fun onActivityStarted(activity: Activity) {
                // The onboarding handles the insets itself (it calls enableEdgeToEdge).
                if (activity !is OnboardingActivity) {
                    EdgeToEdgeCompat.apply(activity)
                }
            }

            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
