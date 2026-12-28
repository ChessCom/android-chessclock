package com.chess.clock.activities;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.provider.Settings;
import android.view.MenuItem;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.chess.clock.BuildConfig;
import com.chess.clock.ClockApplication;
import com.chess.clock.R;
import com.chess.clock.adapters.ThemesAdapter;
import com.chess.clock.entities.AppTheme;
import com.chess.clock.util.ClockDndController;

public class AppSettingsActivity extends BaseActivity {

    private static final String STATE_AWAITING_DND_PERMISSION = "STATE_AWAITING_DND_PERMISSION";

    private boolean soundsEnabled;
    private boolean fullScreenMode;
    private boolean dndWhileRunning;
    private boolean awaitingDndPermission;
    private boolean updatingDndSwitch;
    private ThemesAdapter adapter;
    private ClockDndController dndController;

    private ImageView soundImg;
    private ImageView fullScreenImg;
    private ImageView dndImg;
    private SwitchCompat dndSwitch;

    private final ActivityResultLauncher<Intent> dndSettingsLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> syncDndPermissionState()
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_app_settings);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishWithAnimation();
            }
        });

        dndController = ClockApplication.getDndController(this);
        if (savedInstanceState != null) {
            awaitingDndPermission = savedInstanceState.getBoolean(STATE_AWAITING_DND_PERMISSION, false);
        }
        soundsEnabled = appData.areSoundsEnabled();
        fullScreenMode = appData.getClockFullScreen();
        dndWhileRunning = appData.isDndWhileRunningEnabled() && dndController.isAccessGranted();

        soundImg = findViewById(R.id.soundImg);
        fullScreenImg = findViewById(R.id.fullscreenImg);
        dndImg = findViewById(R.id.dndImg);
        View dndLay = findViewById(R.id.dndLay);
        RecyclerView recycler = findViewById(R.id.themesRecycler);
        SwitchCompat fullScreenSwitch = findViewById(R.id.fullscreenSwitch);
        SwitchCompat soundsSwitch = findViewById(R.id.soundSwitch);
        dndSwitch = findViewById(R.id.dndSwitch);
        dndLay.setVisibility(dndController.isSupported() ? View.VISIBLE : View.GONE);

        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setHomeButtonEnabled(true);
            actionBar.setDisplayHomeAsUpEnabled(true);
            actionBar.setTitle(R.string.app_settings);
        }

        AppTheme selectedTheme = appData.getSelectedTheme();
        adapter = new ThemesAdapter(selectedTheme, theme -> {
            ColorStateList tintChecked = theme.switchColorStateList(this);
            DrawableCompat.setTintList(fullScreenSwitch.getThumbDrawable(), tintChecked);
            DrawableCompat.setTintList(soundsSwitch.getThumbDrawable(), tintChecked);
            DrawableCompat.setTintList(dndSwitch.getThumbDrawable(), tintChecked);
        });
        recycler.setAdapter(adapter);

        fullScreenSwitch.setChecked(fullScreenMode);
        soundsSwitch.setChecked(soundsEnabled);
        setDndSwitchChecked(dndWhileRunning);
        ColorStateList tintChecked = selectedTheme.switchColorStateList(this);
        DrawableCompat.setTintList(fullScreenSwitch.getThumbDrawable(), tintChecked);
        DrawableCompat.setTintList(soundsSwitch.getThumbDrawable(), tintChecked);
        DrawableCompat.setTintList(dndSwitch.getThumbDrawable(), tintChecked);

        fullScreenSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            fullScreenMode = isChecked;
            updateUiState();
        });
        MediaPlayer enableSounds = MediaPlayer.create(this, R.raw.chess_clock_pause);
        soundsSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            soundsEnabled = isChecked;
            updateUiState();
            if (isChecked) {
                enableSounds.start();
            }
        });
        dndSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingDndSwitch) {
                return;
            }
            if (isChecked && !dndController.isAccessGranted()) {
                setDndSwitchChecked(false);
                showDndPermissionDialog();
                return;
            }
            dndWhileRunning = isChecked;
            updateUiState();
        });

        findViewById(R.id.restoreBtn).setOnClickListener(v -> {
            TextView titleView = (TextView) View.inflate(this, R.layout.dialog_title_text_view, null);
            titleView.setText(R.string.restore_default_controls);
            new AlertDialog.Builder(this, R.style.WhiteButtonsDialogTheme)
                    .setMessage(R.string.restore_default_controls_confirmation_message)
                    .setCustomTitle(titleView)
                    .setPositiveButton(R.string.action_confirm, (dialog, id) -> {
                        BaseActivity activity = AppSettingsActivity.this;
                        activity.setResult(Activity.RESULT_OK);
                        activity.finishWithAnimation();
                    })
                    .setNegativeButton(R.string.action_cancel, (dialog, id) -> {
                        // dismiss
                    })
                    .create()
                    .show();
        });

        updateUiState();
        setVersionInfo();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putBoolean(STATE_AWAITING_DND_PERMISSION, awaitingDndPermission);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncDndPermissionState();
    }

    private void showDndPermissionDialog() {
        TextView titleView = (TextView) View.inflate(this, R.layout.dialog_title_text_view, null);
        titleView.setText(R.string.do_not_disturb);
        new AlertDialog.Builder(this, R.style.WhiteButtonsDialogTheme)
                .setCustomTitle(titleView)
                .setMessage(R.string.dnd_permission_dialog_message)
                .setPositiveButton(R.string.open_settings, (dialog, id) -> {
                    try {
                        awaitingDndPermission = true;
                        dndSettingsLauncher.launch(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                    } catch (ActivityNotFoundException e) {
                        awaitingDndPermission = false;
                    }
                })
                .setNegativeButton(R.string.action_cancel, (dialog, id) -> {
                    // dismiss
                })
                .create()
                .show();
    }

    private void syncDndPermissionState() {
        boolean granted = dndController.isAccessGranted();
        if (awaitingDndPermission) {
            awaitingDndPermission = false;
            dndWhileRunning = granted;
        } else if (!granted) {
            dndWhileRunning = false;
        }
        setDndSwitchChecked(dndWhileRunning);
        updateUiState();
    }

    private void setDndSwitchChecked(boolean checked) {
        updatingDndSwitch = true;
        dndSwitch.setChecked(checked);
        updatingDndSwitch = false;
    }

    private void setVersionInfo() {
        TextView versionTv = findViewById(R.id.versionTv);
        String version = getString(R.string.version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE);
        versionTv.setText(version);
    }

    private void updateUiState() {
        soundImg.setImageResource(soundsEnabled ? R.drawable.ic_settings_sound_on : R.drawable.ic_settings_sound_off);
        fullScreenImg.setImageResource(fullScreenMode ? R.drawable.ic_fullscreen : R.drawable.ic_fullscreen_exit);
        dndImg.setImageResource(dndWhileRunning ? R.drawable.ic_do_not_disturb_on : R.drawable.ic_do_not_disturb_off);
    }

    @Override
    protected void onPause() {
        super.onPause();
        appData.saveAppSetup(
                adapter.selectedTheme,
                fullScreenMode,
                soundsEnabled,
                dndWhileRunning
        );
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finishWithAnimation();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

}