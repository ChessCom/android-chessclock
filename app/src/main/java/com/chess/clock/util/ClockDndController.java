package com.chess.clock.util;

import android.app.AutomaticZenRule;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.service.notification.Condition;
import android.service.notification.ZenPolicy;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.chess.clock.R;
import com.chess.clock.activities.AppSettingsActivity;
import com.chess.clock.statics.AppData;

import java.util.Map;

public class ClockDndController {

    private static final String TAG = ClockDndController.class.getSimpleName();
    private static final String CONDITION_URI_STRING = "chessclock://dnd/running";

    public interface DndBackend {
        boolean isSupported();

        boolean isAccessGranted();

        boolean activate();

        boolean deactivate();
    }

    private final DndBackend backend;
    private boolean active;
    private boolean pendingCleanup;

    public ClockDndController(@NonNull Context context, @NonNull AppData appData) {
        this(new AndroidDndBackend(context.getApplicationContext(), appData));
    }

    public ClockDndController(@NonNull DndBackend backend) {
        this.backend = backend;
    }

    public boolean isSupported() {
        return backend.isSupported();
    }

    public boolean isAccessGranted() {
        return backend.isSupported() && backend.isAccessGranted();
    }

    public synchronized boolean isActive() {
        return active;
    }

    public synchronized void update(boolean settingEnabled, boolean clockRunning, boolean activityResumed) {
        boolean shouldBeActive = backend.isSupported()
                && settingEnabled
                && clockRunning
                && activityResumed
                && backend.isAccessGranted();
        if (shouldBeActive) {
            if (!active) {
                active = backend.activate();
                if (active) {
                    pendingCleanup = false;
                }
            }
        } else {
            deactivate();
        }
    }

    public synchronized void deactivate() {
        if (!active && !pendingCleanup) {
            return;
        }
        if (backend.deactivate()) {
            active = false;
            pendingCleanup = false;
        } else {
            active = false;
            pendingCleanup = true;
        }
    }

    public synchronized void deactivateStale() {
        active = false;
        if (!backend.isSupported() || !backend.isAccessGranted()) {
            pendingCleanup = false;
            return;
        }
        pendingCleanup = !backend.deactivate();
    }

    private static class AndroidDndBackend implements DndBackend {

        private final Context context;
        private final AppData appData;
        private final Uri conditionUri;
        @Nullable
        private final NotificationManager notificationManager;

        AndroidDndBackend(@NonNull Context context, @NonNull AppData appData) {
            this.context = context;
            this.appData = appData;
            this.conditionUri = Uri.parse(CONDITION_URI_STRING);
            this.notificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        }

        @Override
        public boolean isSupported() {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
        }

        @Override
        public boolean isAccessGranted() {
            return notificationManager != null && notificationManager.isNotificationPolicyAccessGranted();
        }

        @Override
        public boolean activate() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !isAccessGranted()) {
                return false;
            }
            return setZenRuleState(Condition.STATE_TRUE, true);
        }

        @Override
        public boolean deactivate() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                return true;
            }
            if (!isAccessGranted()) {
                return false;
            }
            return setZenRuleState(Condition.STATE_FALSE, false);
        }

        @RequiresApi(api = Build.VERSION_CODES.Q)
        private boolean setZenRuleState(int conditionState, boolean createIfMissing) {
            if (notificationManager == null) {
                return false;
            }
            try {
                String ruleId = findExistingRuleId();
                if (ruleId == null) {
                    if (!createIfMissing) {
                        return true;
                    }
                    ruleId = notificationManager.addAutomaticZenRule(buildZenRule());
                    if (ruleId == null) {
                        return false;
                    }
                    appData.setDndRuleId(ruleId);
                } else if (createIfMissing) {
                    AutomaticZenRule existing = notificationManager.getAutomaticZenRule(ruleId);
                    if (existing != null && !existing.isEnabled()) {
                        return false;
                    }
                    if (existing != null) {
                        notificationManager.updateAutomaticZenRule(ruleId, buildZenRule());
                    }
                }
                String summary = context.getString(R.string.dnd_rule_trigger_description);
                Condition condition = new Condition(conditionUri, summary, conditionState);
                notificationManager.setAutomaticZenRuleState(ruleId, condition);
                return true;
            } catch (SecurityException | IllegalArgumentException e) {
                Log.w(TAG, "Failed to update Zen rule state", e);
                return false;
            }
        }

        @RequiresApi(api = Build.VERSION_CODES.Q)
        @Nullable
        private String findExistingRuleId() {
            if (notificationManager == null) {
                return null;
            }
            Map<String, AutomaticZenRule> rules = notificationManager.getAutomaticZenRules();
            if (rules == null || rules.isEmpty()) {
                return null;
            }
            String savedId = appData.getDndRuleId();
            if (savedId != null && rules.containsKey(savedId)) {
                return savedId;
            }
            for (Map.Entry<String, AutomaticZenRule> entry : rules.entrySet()) {
                AutomaticZenRule rule = entry.getValue();
                if (rule != null && conditionUri.equals(rule.getConditionId())) {
                    appData.setDndRuleId(entry.getKey());
                    return entry.getKey();
                }
            }
            return null;
        }

        @RequiresApi(api = Build.VERSION_CODES.Q)
        private AutomaticZenRule buildZenRule() {
            String name = context.getString(R.string.dnd_rule_name);
            ComponentName configActivity = new ComponentName(context, AppSettingsActivity.class);
            ZenPolicy policy = new ZenPolicy.Builder()
                    .disallowAllSounds()
                    .allowMedia(true)
                    .allowAlarms(true)
                    .hideAllVisualEffects()
                    .showInNotificationList(true)
                    .build();

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                return new AutomaticZenRule.Builder(name, conditionUri)
                        .setType(AutomaticZenRule.TYPE_IMMERSIVE)
                        .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                        .setZenPolicy(policy)
                        .setConfigurationActivity(configActivity)
                        .setTriggerDescription(context.getString(R.string.dnd_rule_trigger_description))
                        .setEnabled(true)
                        .build();
            }

            return new AutomaticZenRule(
                    name,
                    null,
                    configActivity,
                    conditionUri,
                    policy,
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                    true
            );
        }
    }
}
