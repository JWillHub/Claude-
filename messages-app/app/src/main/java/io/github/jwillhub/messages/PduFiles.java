package io.github.jwillhub.messages;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/** Lets the phone's MMS service read a picture message we're sending, or write one it downloaded for us. */
public final class PduFiles extends ContentProvider {
    static final String AUTH = "io.github.jwillhub.messages.pdu";

    static File dir(Context c) { File d = new File(c.getCacheDir(), "mms"); d.mkdirs(); return d; }
    static File file(Context c, String name) { return new File(dir(c), name); }
    static Uri uri(File f) { return new Uri.Builder().scheme("content").authority(AUTH).appendPath(f.getName()).build(); }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.contains("..")) throw new FileNotFoundException();
        File f = file(getContext(), name);
        int m = ParcelFileDescriptor.parseMode(mode);
        if (mode.contains("w")) m |= ParcelFileDescriptor.MODE_CREATE;
        return ParcelFileDescriptor.open(f, m);
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return "application/vnd.wap.mms-message"; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
