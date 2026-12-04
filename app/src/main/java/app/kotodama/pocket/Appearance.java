package app.kotodama.pocket;

import android.content.Context;
import android.content.res.Configuration;

final class Appearance {
  static final String[] OPTIONS = {"System default", "Light", "Dark"};

  static int mode(Context c) {
    return c.getSharedPreferences("display", 0).getInt("mode", 0);
  }

  static void select(Context c, int mode) {
    c.getSharedPreferences("display", 0).edit().putInt("mode", mode).apply();
  }

  static boolean dark(Context c) {
    int mode = mode(c);
    return mode == 2
        || (mode == 0
            && (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES);
  }

  static int style(Context c) {
    return dark(c)
        ? android.R.style.Theme_Material_NoActionBar
        : android.R.style.Theme_Material_Light_NoActionBar;
  }

  static int paper(Context c) {
    return dark(c) ? 0xff15231f : 0xfffaf6ed;
  }

  static int ink(Context c) {
    return dark(c) ? 0xffe0efe6 : 0xff183d35;
  }
}
