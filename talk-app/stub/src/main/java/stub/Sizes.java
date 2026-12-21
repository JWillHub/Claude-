package stub;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

/** Draws the widget's three layouts at several sizes, for the test's screenshot. */
public class Sizes extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setGravity(17); root.setBackgroundColor(0xFF6A7F9C);
        try {
            Context c = createPackageContext("io.github.jwillhub.talk", 0);
            Object[][] all = {{"widget_small", 85, 85}, {"widget_wide", 374, 95}, {"widget_strip", 230, 60}, {"widget_strip", 150, 42}, {"widget_tall", 112, 142}, {"widget_tall", 179, 204}, {"widget_tall", 374, 150}};
            float d = getResources().getDisplayMetrics().density;
            for (Object[] a : all) {
                int id = c.getResources().getIdentifier((String) a[0], "layout", c.getPackageName());
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams((int) ((int) a[1] * d), (int) ((int) a[2] * d));
                p.topMargin = 24;
                root.addView(LayoutInflater.from(c).inflate(id, root, false), p);
            }
        } catch (Exception e) { throw new RuntimeException(e); }
        setContentView(root);
    }
}
