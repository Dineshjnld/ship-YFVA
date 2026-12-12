package ai.omnidot.notes;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

final class Store extends SQLiteOpenHelper {
    static final class Entry {
        final String id, title, body;
        final long updated;
        Entry(String id, String title, String body, long updated) {
            this.id = id;
            this.title = title;
            this.body = body;
            this.updated = updated;
        }
    }

    Store(Context context) { super(context, "notes.db", null, 2); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE notes (id TEXT PRIMARY KEY, title TEXT NOT NULL, body TEXT NOT NULL, updated INTEGER NOT NULL DEFAULT 0)");
        createContext(db);
    }
    private void createContext(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE task_context (slot INTEGER PRIMARY KEY CHECK(slot=1), title TEXT NOT NULL, body TEXT NOT NULL, updated INTEGER NOT NULL)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion == 1 && newVersion == 2) {
            db.execSQL("ALTER TABLE notes ADD COLUMN updated INTEGER NOT NULL DEFAULT 0");
            createContext(db);
            return;
        }
        throw new IllegalStateException("Unsupported database version");
    }

    private ContentValues values(String title, String body) {
        ContentValues fields = new ContentValues();
        fields.put("title", title);
        fields.put("body", body);
        fields.put("updated", System.currentTimeMillis());
        return fields;
    }
    private Entry read(Cursor row) {
        return new Entry(row.getString(0), row.getString(1), row.getString(2), row.getLong(3));
    }
    Entry note(String id) {
        if (id == null) return null;
        try (Cursor row = getReadableDatabase().rawQuery(
                "SELECT id,title,body,updated FROM notes WHERE id=?", new String[]{id})) {
            return row.moveToFirst() ? read(row) : null;
        }
    }
    List<Entry> notes(int limit) {
        List<Entry> result = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT id,title,substr(body,1,120),updated FROM notes ORDER BY updated DESC,rowid DESC LIMIT ?",
                new String[]{Integer.toString(limit)})) {
            while (rows.moveToNext()) result.add(read(rows));
        }
        return result;
    }
    void insert(String key, String title, String body) {
        ContentValues fields = values(title, body);
        fields.put("id", key);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Entry existing = note(key);
            if (existing == null) db.insertOrThrow("notes", null, fields);
            else if (!existing.title.equals(title) || !existing.body.equals(body)) {
                throw new IllegalArgumentException("Note key already exists");
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    boolean edit(String key, String title, String body) {
        return getWritableDatabase().update("notes", values(title, body), "id=?", new String[]{key}) == 1;
    }
    void deleteNote(String key) {
        getWritableDatabase().delete("notes", "id=?", new String[]{key});
    }
    Entry context() {
        try (Cursor row = getReadableDatabase().rawQuery(
                "SELECT 'context',title,body,updated FROM task_context WHERE slot=1", null)) {
            return row.moveToFirst() ? read(row) : null;
        }
    }
    void saveContext(String title, String body) {
        ContentValues fields = values(title, body);
        fields.put("slot", 1);
        getWritableDatabase().replaceOrThrow("task_context", null, fields);
    }
    void clearContext() { getWritableDatabase().delete("task_context", "slot=1", null); }
}
