package org.stjr.srb2;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.widget.TextView;

/** A separate, private process waits for the SDL process to save and exit. */
public class RestartActivity extends Activity {
    static final String SERVER = "org.srb2.optimized.CLEAN_JOIN";
    private final Handler handler = new Handler();
    private long deadline;
    private int previousPid;
    private String server;

    static boolean validServer(String value) {
        return value != null && value.length() > 0 && value.length() < 96
                && value.matches("[A-Za-z0-9.:%_\\[\\]-]+");
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        server = getIntent().getStringExtra(SERVER);
        previousPid = getIntent().getIntExtra("previousPid", 0);
        if (!validServer(server) || previousPid <= 0) { finish(); return; }
        TextView status = new TextView(this);
        status.setText("Restarting SRB2 to join the server…");
        status.setTextSize(22);
        status.setGravity(android.view.Gravity.CENTER);
        setContentView(status);
        deadline = SystemClock.uptimeMillis() + 15000;
        handler.post(new Runnable() {
            @Override public void run() {
                boolean running = false;
                ActivityManager manager = (ActivityManager)getSystemService(ACTIVITY_SERVICE);
                java.util.List<ActivityManager.RunningAppProcessInfo> processes = manager.getRunningAppProcesses();
                if (processes != null) for (ActivityManager.RunningAppProcessInfo process : processes)
                    if (process.pid == previousPid) running = true;
                if (running && SystemClock.uptimeMillis() < deadline) {
                    handler.postDelayed(this, 100);
                    return;
                }
                if (running) {
                    status.setText("SRB2 could not finish restarting. Please reopen the game and join the server again.");
                    return;
                }
                Intent game = new Intent(RestartActivity.this, SRB2Game.class);
                game.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                game.putExtra(SERVER, server);
                startActivity(game);
                finishAndRemoveTask();
            }
        });
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
        // This activity has its own process and retains no game state.
        if (isFinishing()) android.os.Process.killProcess(android.os.Process.myPid());
    }
}
