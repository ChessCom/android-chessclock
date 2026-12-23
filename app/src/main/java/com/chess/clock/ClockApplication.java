package com.chess.clock;

import android.app.Application;
import android.content.Context;

import com.chess.clock.manager.ChessClockManager;
import com.chess.clock.manager.ChessClockManagerImpl;
import com.chess.clock.statics.AppData;
import com.chess.clock.util.ClockDndController;

public class ClockApplication extends Application {
    private static ChessClockManager clockManager;
    private static ClockDndController dndController;

    @Override
    public void onCreate() {
        super.onCreate();
        getDndController(this).deactivateStale();
        Thread.UncaughtExceptionHandler previousHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                if (dndController != null) {
                    dndController.deactivate();
                }
            } catch (Throwable ignored) {
                // Best-effort cleanup before chaining to the default handler.
            } finally {
                if (previousHandler != null) {
                    previousHandler.uncaughtException(thread, throwable);
                }
            }
        });
    }

    public static ChessClockManager getClockManager() {
        if (clockManager == null) {
            clockManager = new ChessClockManagerImpl();
        }
        return clockManager;
    }

    public static ClockDndController getDndController(Context context) {
        if (dndController == null) {
            Context appContext = context.getApplicationContext();
            dndController = new ClockDndController(appContext, new AppData(appContext));
        }
        return dndController;
    }
}
