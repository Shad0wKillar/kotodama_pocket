package app.kotodama.pocket;

import android.content.*;

enum Output {
  INSERT("Insert into field", "Insert text"),
  COPY("Copy to clipboard", "Copy text"),
  BOTH("Insert and copy", "Insert and copy");
  final String label, action;

  Output(String label, String action) {
    this.label = label;
    this.action = action;
  }

  static Output load(Context c) {
    String choice = c.getSharedPreferences("output", 0).getString("destination", INSERT.name());
    for (Output o : values()) if (o.name().equals(choice)) return o;
    return INSERT;
  }

  void save(Context c) {
    c.getSharedPreferences("output", 0).edit().putString("destination", name()).apply();
  }
}
