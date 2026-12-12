package ai.omnidot.notes;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.sqlite.SQLiteException;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static ai.omnidot.notes.NativeStyle.*;

public final class NotesActivity extends Activity {
    private enum Screen { HOME, NOTES, NOTE, EDIT_NOTE, CONTEXT, EDIT_CONTEXT }
    private NativeStyle ui;
    private LinearLayout page;
    private Store store;
    private Screen screen = Screen.HOME, noteParent = Screen.HOME;
    private String key, initialTitle = "", initialBody = "";
    private EditText titleInput, bodyInput;
    private int noteLimit = 25;
    private boolean resumed;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        if (saved == null) {
            key = getIntent().getStringExtra("key");
            screen = key == null ? Screen.HOME : Screen.NOTE;
        } else {
            screen = Screen.valueOf(saved.getString("screen"));
            noteParent = Screen.valueOf(saved.getString("parent"));
            noteLimit = saved.getInt("limit", 25);
            key = saved.getString("key");
        }
        render();
        if (saved != null && editing() && saved.containsKey("draft_title")) {
            initialTitle = saved.getString("initial_title", "");
            initialBody = saved.getString("initial_body", "");
            titleInput.setText(saved.getString("draft_title"));
            bodyInput.setText(saved.getString("draft_body"));
        }
    }
    @Override protected void onResume() {
        super.onResume();
        if (resumed && !editing()) render();
        resumed = true;
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        key = intent.getStringExtra("key");
        noteParent = Screen.HOME;
        navigate(key == null ? Screen.HOME : Screen.NOTE);
    }
    @Override public void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("screen", screen.name()); out.putString("parent", noteParent.name());
        out.putInt("limit", noteLimit); out.putString("key", key);
        if (editing()) {
            out.putString("initial_title", initialTitle); out.putString("initial_body", initialBody);
            out.putString("draft_title", titleInput.getText().toString());
            out.putString("draft_body", bodyInput.getText().toString());
        }
    }
    @Override public void onDestroy() { store.close(); super.onDestroy(); }

    private boolean editing() { return screen == Screen.EDIT_NOTE || screen == Screen.EDIT_CONTEXT; }
    private void navigate(Screen next) {
        View focus = getCurrentFocus();
        if (focus != null && editing()) {
            InputMethodManager manager = (InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
            if (manager != null) manager.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
        screen = next;
        render();
    }
    private void render() {
        ui = new NativeStyle(this);
        page = ui.page;
        page.setFocusableInTouchMode(true);
        titleInput = bodyInput = null;
        switch (screen) {
            case HOME: home(); break;
            case NOTES: noteIndex(); break;
            case NOTE: noteDetail(); break;
            case EDIT_NOTE: editor(false); break;
            case CONTEXT: taskDetail(); break;
            case EDIT_CONTEXT: editor(true); break;
        }
        page.requestFocus();
    }
    private void gap(int n) { ui.gap(page, n); }
    private String date(long value) {
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(value));
    }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
    private void header() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(ui.signal(true), ui.dp(33), ui.dp(33));
        TextView brand = ui.text(row, "OmniDot", 22, INK, true);
        brand.setPadding(ui.dp(9),0,ui.dp(7),0);
        TextView ai = ui.text(row, "AI", 12, LILAC, true);
        ai.setPadding(ui.dp(6),ui.dp(3),ui.dp(6),ui.dp(3));
        ai.setBackground(ui.surface(HEADER,BORDER,5));
        page.addView(row); gap(18);
    }
    private void backHeader(String destination) {
        Button back = ui.button(page, "‹  " + destination, false, this::onBackPressed);
        back.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        gap(14);
    }
    private void home() {
        setTitle("OmniDot AI");
        header();
        LinearLayout hero = ui.card(page, HEADER);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL); hero.addView(top);
        LinearLayout copy = ui.column();
        top.addView(copy, new LinearLayout.LayoutParams(0,-2,1));
        ui.text(copy, "ElevenLabs voice agent", 13, LILAC, true);
        ui.gap(copy, 5);
        ui.heading(copy, "Voice console", 32);
        if (getResources().getConfiguration().fontScale <= 1.45f) {
            top.addView(ui.signal(false), ui.dp(66), ui.dp(66));
        }
        ui.gap(hero, 9);
        ui.text(hero, "Keep talking to OmniDot while you switch apps.", 16, MUTED, false);
        ui.gap(hero, 13);
        ui.button(hero, "Start floating voice", true, this::openFloatingVoice).setId(R.id.start_floating_voice);
        ui.gap(hero, 6);
        ui.button(hero, "Open voice & approvals", false, () -> openConsole(null)).setId(R.id.open_console);
        ui.gap(hero, 8);
        ui.text(hero, ConsoleActivity.isLinked(this) ? "Laptop link saved" : "Laptop link required", 13, AQUA, false)
                .setId(R.id.link_status);
        boolean mic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        boolean overlay = Settings.canDrawOverlays(this);
        if (!mic || !overlay) {
            ui.gap(hero, 4);
            String access = !mic && !overlay ? "microphone and display-over-apps access"
                    : !mic ? "microphone access" : "display-over-apps access";
            ui.text(hero, "Floating voice needs " + access + ".", 13, MUTED, false);
        }
        gap(16);
        LinearLayout task = ui.card(page, PANEL);
        ui.heading(task, "Saved task", 21);
        Store.Entry context = store.context();
        ui.gap(task, 6);
        if (context == null) {
            ui.text(task,"Keep a task and its next step here to resume later.",15,MUTED,false);
            ui.gap(task,9);
            ui.button(task,"Save a task",false,()->navigate(Screen.EDIT_CONTEXT));
        } else {
            ui.clamp(ui.text(task,context.title,18,INK,true),2);
            if (!context.body.isEmpty()) {
                ui.gap(task,4);
                ui.clamp(ui.text(task,context.body,15,MUTED,false),2);
            }
            ui.gap(task,10);
            ui.button(task, "Resume task", true, () -> openConsole(context)).setId(R.id.resume_task);
            ui.gap(task,5);
            ui.button(task, "Inspect saved task", false, () -> navigate(Screen.CONTEXT));
        }
        gap(18); ui.heading(page, "Notes", 23); gap(7);
        ui.button(page, "Create note", false, () -> newNote(Screen.HOME)).setId(R.id.new_note);
        List<Store.Entry> notes = store.notes(4);
        if (notes.isEmpty()) {
            gap(7); ui.text(page,"Your notes stay on this device.",14,MUTED,false);
        } else {
            for (int i=0;i<Math.min(3,notes.size());i++) noteRow(notes.get(i),Screen.HOME);
            if (notes.size() > 3) {
                gap(8); ui.button(page, "View all notes", false, () -> navigate(Screen.NOTES));
            }
        }
    }
    private void openConsole(Store.Entry saved) {
        Intent intent = new Intent().setClassName(this, "ai.omnidot.notes.ConsoleActivity");
        if (saved != null) {
            intent.putExtra("resume_topic", saved.title);
            intent.putExtra("resume_context", saved.body.isEmpty() ? saved.title : saved.title + "\n" + saved.body);
        }
        try { startActivity(intent); }
        catch (ActivityNotFoundException error) { toast("Voice console is unavailable in this build."); }
    }
    private void openFloatingVoice() {
        Intent intent = new Intent().setClassName(this, "ai.omnidot.notes.FloatingVoiceActivity");
        try { startActivity(intent); }
        catch (ActivityNotFoundException error) { toast("Floating voice is unavailable in this build."); }
    }
    private void noteRow(Store.Entry entry, Screen parent) {
        gap(7);
        LinearLayout row = ui.card(page, PANEL);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44696994),
                ui.surface(PANEL, BORDER, 12), null));
        ui.clamp(ui.text(row,entry.title,17,INK,true),2);
        if (!entry.body.isEmpty()) {
            ui.gap(row,4);
            ui.clamp(ui.text(row, entry.body.replace('\n',' '),14,MUTED,false),1);
        }
        row.setFocusable(true);
        row.setContentDescription("Open note: " + entry.title);
        row.setOnClickListener(v -> {noteParent=parent; key=entry.id; navigate(Screen.NOTE);});
    }
    private void noteIndex() {
        setTitle("Notes");
        backHeader("Home"); ui.heading(page,"All notes",30); gap(12);
        ui.button(page,"Create note",true,()->newNote(Screen.NOTES)).setId(R.id.new_note);
        List<Store.Entry> items = store.notes(noteLimit + 1);
        for(int i=0;i<Math.min(noteLimit,items.size());i++)noteRow(items.get(i),Screen.NOTES);
        if (items.size()>noteLimit) {
            gap(8); ui.button(page,"Show more notes",false,()->{noteLimit+=25; render();});
        }
        if (items.isEmpty()) { gap(8); ui.text(page,"Your notes stay on this device.",15,MUTED,false); }
    }
    private void newNote(Screen parent) {
        key = null; noteParent = parent; navigate(Screen.EDIT_NOTE);
    }
    private void noteDetail() {
        Store.Entry note = store.note(key);
        if (note == null) { key=null; navigate(noteParent); return; }
        setTitle("Saved note"); backHeader(noteParent == Screen.NOTES ? "Notes" : "Home");
        TextView provenance = ui.text(page, "Saved on this device", 14, AQUA, true);
        provenance.setId(R.id.saved_key);
        provenance.setContentDescription("Saved note " + note.id);
        gap(8); ui.heading(page, note.title, 30).setId(R.id.saved_title);
        gap(12); TextView body = ui.text(page,note.body,18,INK,false);
        body.setId(R.id.saved_body); body.setTextIsSelectable(true);
        if(note.updated > 0) { gap(9); ui.text(page, date(note.updated), 13,MUTED,false); }
        gap(18); ui.button(page, "Edit note", true, ()->navigate(Screen.EDIT_NOTE)).setId(R.id.edit_note);
        gap(6);
        ui.button(page, "Delete note", false, () -> confirm("Delete note?", note.title,
                "Delete", () -> {
                    store.deleteNote(note.id); key=null; navigate(noteParent); toast("Note deleted");
                })).setTextColor(DANGER);
    }
    private void taskDetail() {
        Store.Entry task = store.context();
        if (task == null) { navigate(Screen.HOME); return; }
        setTitle("Saved task"); backHeader("Home");
        ui.text(page, "Saved task",14,AQUA,true); gap(7);
        ui.heading(page,task.title,30);
        if (!task.body.isEmpty()) { gap(12); ui.text(page,task.body,18,INK,false).setTextIsSelectable(true); }
        gap(10); ui.text(page,"Saved on this device · " + date(task.updated),13,MUTED,false);
        gap(18); ui.button(page,"Resume task",true,()->openConsole(task)).setId(R.id.resume_task);
        gap(6); ui.button(page,"Edit saved task",false,()->navigate(Screen.EDIT_CONTEXT));
        gap(6); ui.button(page,"Clear saved task",false,()->confirm("Clear saved task?", task.title,
                "Clear",()->{store.clearContext();navigate(Screen.HOME);toast("Saved task cleared");})).setTextColor(DANGER);
    }
    private void editor(boolean task) {
        Store.Entry existing = task ? store.context() : store.note(key);
        setTitle(task ? "Save task" : "Edit note");
        backHeader(existing != null ? (task?"Saved task":"Note") : (noteParent==Screen.NOTES && !task?"Notes":"Home"));
        ui.heading(page, task ? (existing == null ? "Save a task" : "Edit saved task") :
                (existing == null ? "Create note" : "Edit note"), 29);
        if (task) { gap(6); ui.text(page,"Only save details you want to keep on this device.",15,MUTED,false); }
        gap(17);
        initialTitle = existing == null ? "" : existing.title;
        initialBody = existing == null ? "" : existing.body;
        titleInput = ui.field(page, R.id.editor_title, task?"Task name":"Title", initialTitle,
                task?"What are you working on?":"Note title",240,false);
        gap(13);
        bodyInput = ui.field(page, R.id.editor_body, task?"Context or next step (optional)":"Note text", initialBody,
                task?"Where should you pick up?":"Write your note",2000,true);
        gap(16);
        ui.button(page, task?"Save task":"Save note",true,() -> save(task)).setId(R.id.editor_save);
    }
    private void save(boolean task) {
        String title = titleInput.getText().toString().trim(), body = bodyInput.getText().toString().trim();
        if(title.isEmpty()) { titleInput.setError("Enter a title");titleInput.requestFocus();return; }
        if(!task && body.isEmpty()) { bodyInput.setError("Enter note text");bodyInput.requestFocus();return; }
        try {
            if(task) {
                store.saveContext(title,body); navigate(Screen.CONTEXT);
            } else {
                if(key==null) {
                    String id = UUID.randomUUID().toString().replace("-","");
                    store.insert(id,title,body); key=id;
                } else if (!store.edit(key,title,body)) {
                    toast("The note no longer exists. Save again to create a new note."); key=null;return;
                }
                navigate(Screen.NOTE);
            }
            toast(task?"Task saved":"Note saved");
        } catch (SQLiteException error) { toast("Could not save. Check available storage and try again."); }
    }
    private void confirm(String title, String message, String positive, Runnable accepted) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title).setMessage(message).setNegativeButton("Cancel",null)
                .setPositiveButton(positive,(dialog,which)->accepted.run()).show();
    }
    @Override public void onBackPressed() {
        if(editing()) {
            Runnable leave = () -> navigate(screen == Screen.EDIT_CONTEXT ?
                    (store.context() == null ? Screen.HOME : Screen.CONTEXT) : (key==null ? noteParent : Screen.NOTE));
            if (!initialTitle.contentEquals(titleInput.getText()) || !initialBody.contentEquals(bodyInput.getText()))
                confirm("Discard unsaved changes?", "Your edits have not been saved.", "Discard", leave);
            else leave.run();
        } else if (screen == Screen.NOTE) { key=null; navigate(noteParent); }
        else if (screen == Screen.HOME) super.onBackPressed();
        else navigate(Screen.HOME);
    }
}
