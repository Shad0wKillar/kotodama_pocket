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
    if (dynamic(c)) return dark(c) ? R.style.PocketDarkDynamic : R.style.PocketLightDynamic;
    return dark(c) ? R.style.PocketDark : R.style.PocketLight;
  }

  static boolean dynamic(Context c) {
    return android.os.Build.VERSION.SDK_INT >= 31
        && c.getSharedPreferences("display", 0).getBoolean("dynamic", true);
  }

  static int accent(Context c) {
    if (dynamic(c))
      return c.getColor(
          dark(c) ? android.R.color.system_accent1_200 : android.R.color.system_accent1_700);
    return dark(c) ? 0xffa2d9c7 : 0xff215f52;
  }

  static int paper(Context c) {
    if (dynamic(c))
      return c.getColor(
          dark(c) ? android.R.color.system_neutral1_900 : android.R.color.system_neutral1_50);
    return dark(c) ? 0xff15231f : 0xfffaf6ed;
  }

  static int ink(Context c) {
    if (dynamic(c))
      return c.getColor(
          dark(c) ? android.R.color.system_neutral1_50 : android.R.color.system_neutral1_900);
    return dark(c) ? 0xffe0efe6 : 0xff183d35;
  }
}
