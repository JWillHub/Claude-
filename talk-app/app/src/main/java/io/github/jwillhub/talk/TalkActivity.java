package io.github.jwillhub.talk;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/** Has no screen of its own: opens a new Claude chat, and has PressService press the voice button there. */
public class TalkActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!PressService.isOn(this)) {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (openClaude()) {
            PressService.arm();
        } else {
            Toast.makeText(this, R.string.no_claude, Toast.LENGTH_LONG).show();
        }
        finish();
    }

    private boolean openClaude() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://claude.ai/new"))
                    .setPackage(PressService.CLAUDE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException e) {
            Intent home = getPackageManager().getLaunchIntentForPackage(PressService.CLAUDE);
            if (home == null) return false;
            startActivity(home);
            return true;
        }
    }
}
