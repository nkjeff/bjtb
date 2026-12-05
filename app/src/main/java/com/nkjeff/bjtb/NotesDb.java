package com.nkjeff.bjtb;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONArray;
import org.json.JSONObject;

public final class NotesDb extends SQLiteOpenHelper {
    public NotesDb(Context c) { super(c, "notes.db", null, 1); }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE notes (id TEXT PRIMARY KEY, title TEXT NOT NULL, body TEXT NOT NULL, updated INTEGER NOT NULL, deleted INTEGER NOT NULL DEFAULT 0)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {}
    public synchronized JSONArray exportAll() throws Exception {
        JSONArray a = new JSONArray();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id,title,body,updated,deleted FROM notes", null)) {
            while (c.moveToNext()) {
                JSONObject o = new JSONObject();
                o.put("id", c.getString(0)); o.put("title", c.getString(1));
                o.put("body", c.getString(2)); o.put("updated", c.getLong(3));
                o.put("deleted", c.getInt(4) != 0); a.put(o);
            }
        }
        return a;
    }
    public synchronized void merge(JSONArray items) throws Exception {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (int i=0;i<items.length();i++) {
                JSONObject o=items.getJSONObject(i);
                String id=o.getString("id");
                long incoming=o.getLong("updated");
                long current=-1;
                try (Cursor c=db.rawQuery("SELECT updated FROM notes WHERE id=?",new String[]{id})) {
                    if(c.moveToFirst()) current=c.getLong(0);
                }
                if(incoming>current) {
                    ContentValues v=new ContentValues();
                    v.put("id",id); v.put("title",o.optString("title",""));
                    v.put("body",o.optString("body","")); v.put("updated",incoming);
                    v.put("deleted",o.optBoolean("deleted",false)?1:0);
                    db.insertWithOnConflict("notes",null,v,SQLiteDatabase.CONFLICT_REPLACE);
                }
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    public synchronized void save(String id,String title,String body,long time) {
        ContentValues v=new ContentValues();
        v.put("id",id); v.put("title",title); v.put("body",body); v.put("updated",time); v.put("deleted",0);
        getWritableDatabase().insertWithOnConflict("notes",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    public synchronized void delete(String id,long time) {
        ContentValues v=new ContentValues(); v.put("deleted",1); v.put("updated",time);
        getWritableDatabase().update("notes",v,"id=?",new String[]{id});
    }
    public synchronized Cursor visibleNotes() {
        return getReadableDatabase().rawQuery("SELECT id,title,body,updated FROM notes WHERE deleted=0 ORDER BY updated DESC",null);
    }
}