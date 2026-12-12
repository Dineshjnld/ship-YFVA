package ai.omnidot.notes;

import android.app.Activity;
import android.content.Intent;
import android.database.sqlite.SQLiteException;
import android.os.Bundle;

public final class WriteNoteActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Intent input = getIntent();
        String key = input.getStringExtra("key");
        String title = input.getStringExtra("title");
        String body = input.getStringExtra("body");
        if (key != null && key.matches("[a-f0-9]{32}") && title != null && !title.trim().isEmpty()
                && title.length() <= 240 && body != null && !body.trim().isEmpty() && body.length() <= 2000) {
            try (Store store = new Store(this)) {
                store.insert(key, title, body);
                startActivity(new Intent(this, NotesActivity.class).putExtra("key", key));
            } catch (SQLiteException | IllegalArgumentException unavailable) {
                // A failed write must never expose an existing note as a verified outcome.
            }
        }
        finish();
    }
}
